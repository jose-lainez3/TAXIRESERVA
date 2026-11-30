import { DurableObject } from "cloudflare:workers";
import { validBooking, fingerprint, overlapMessage, resolveAccount, accountNamespace, calendarConflictMessage, bookingReminders } from "./rules.mjs";
const response=(data,status=200)=>Response.json(data,{status,headers:{"Cache-Control":"no-store"}});
const base="https://www.googleapis.com/calendar/v3/";
const revision="2026-11-30-diagnostics-2";
function diagnostic(stage,e){
  // Do not log tokens, calendar IDs, titles, request bodies or upstream error text.
  console.error("booking_error",JSON.stringify({revision,stage,type:e?.name||"Error"}));
}
async function health(env){
  try{
    const stub=env.BOOKINGS.get(env.BOOKINGS.idFromName("service-health-v1"));
    const r=await stub.fetch("https://internal/health");
    if(!r.ok)throw Error("storage health");
    const j=await r.json();
    if(j.storage!=="ok")throw Error("storage health");
    return response({service:"TaxiReserva",configured:true,mode:"independent-accounts",revision,storage:"ok"});
  }catch(e){diagnostic("health-storage",e);return response({service:"TaxiReserva",configured:!!env.BOOKINGS,mode:"independent-accounts",revision,storage:"error"},503)}
}
async function google(token,path,method="GET",body){
  // Manual mode is supported by older Workers runtimes; never follow a redirect with credentials.
  const r=await fetch(base+path,{method,redirect:"manual",signal:AbortSignal.timeout(12000),headers:{Authorization:token,"Content-Type":"application/json"},...(body?{body:JSON.stringify(body)}:{})});
  if(r.status>=300&&r.status<400)throw Error("Unexpected Google redirect");
  return r;
}
async function authorize(token,calendar,env){
  let page="";const calendars=[];
  do {
    const r=await google(token,"users/me/calendarList?maxResults=250&showHidden=true"+(page?"&pageToken="+encodeURIComponent(page):""));
    if(!r.ok)throw new Error("GOOGLE_AUTH_HTTP_"+r.status);
    const j=await r.json();
    calendars.push(...(j.items||[]));
    page=j.nextPageToken||"";
  }while(page);
  return resolveAccount(calendars,calendar,env.BOOKING_ALLOWED_ACCOUNTS);
}
export default {
  async fetch(request,env){
    const u=new URL(request.url);
    if(request.method==="GET"&&u.pathname==="/health")return health(env);
    if(request.method!=="POST"||u.pathname!=="/v1/reservations")return response({message:"Ruta no disponible"},404);
    const token=request.headers.get("Authorization")||"";
    if(!/^Bearer [^\s]+$/.test(token)||token.length>8192)return response({message:"Autorización Google requerida"},401);
    let stage="input";
    try{
      const raw=await request.text();if(raw.length>20000)return response({message:"Solicitud demasiado grande"},413);
      let b;try{b=JSON.parse(raw)}catch{return response({message:"JSON inválido"},400)}
      if(!validBooking(b,Date.now()))return response({message:"Datos de reserva o calendario inválidos"},400);
      stage="google-authorization";
      const account=await authorize(token,b.calendar,env);
      if(!account)return response({message:"La cuenta no está autorizada o el calendario no es de su propiedad."},403);
      stage="account-namespace";
      const namespace=await accountNamespace(account);
      stage="durable-object";
      return await env.BOOKINGS.get(env.BOOKINGS.idFromName(namespace)).fetch("https://internal/reserve",{method:"POST",headers:{Authorization:token,"Content-Type":"application/json"},body:JSON.stringify(b)});
    }catch(e){diagnostic(stage,e);const code=/^GOOGLE_AUTH_HTTP_(\d+)$/.exec(String(e?.message||""));if(code)return response({message:"Google no autorizó la consulta (HTTP "+code[1]+"). Reconecta Google Calendar."},Number(code[1])===401?401:503);return response({message:"No se pudo confirmar la reserva. Etapa: "+stage+". No utilices otro canal para reintentar.",code:"BOOKING_"+stage.toUpperCase(),revision},503)}
  }
};
export class BookingCoordinator extends DurableObject {
  constructor(ctx,env){
    super(ctx,env);this.active=new Set();
    this.sql=ctx.storage.sql;
    this.sql.exec("CREATE TABLE IF NOT EXISTS bookings (id TEXT PRIMARY KEY, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL, fingerprint TEXT NOT NULL, state TEXT NOT NULL CHECK(state IN ('pending','confirmed')))");
    const columns=this.sql.exec("PRAGMA table_info(bookings)").toArray();
    if(!columns.some(c=>c.name==="title"))this.sql.exec("ALTER TABLE bookings ADD COLUMN title TEXT");
    this.sql.exec("CREATE INDEX IF NOT EXISTS bookings_interval ON bookings(start_ms,end_ms)");
  }
  async fetch(request){
    if(request.method==="GET"&&new URL(request.url).pathname==="/health"){
      try{
        const ok=this.ctx.storage.transactionSync(()=>this.sql.exec("SELECT 1 AS ok").one().ok===1);
        return response({storage:ok?"ok":"error"},ok?200:503);
      }catch(e){diagnostic("storage-transaction",e);return response({storage:"error"},503)}
    }
    const b=await request.json(),token=request.headers.get("Authorization"),id=b.id,hash=await fingerprint(b);
    if(this.active.has(id))return response({message:"La misma reserva está siendo procesada; revisa la agenda."},425);
    this.active.add(id);
    let stage="storage-claim";
    try{
      const claim=this.ctx.storage.transactionSync(()=>{
        const own=this.sql.exec("SELECT * FROM bookings WHERE id=?",id).toArray()[0];
        if(own&&own.fingerprint!==hash)return {error:"Identificador reutilizado con otros datos"};
        const other=this.sql.exec("SELECT start_ms,end_ms,title,state FROM bookings WHERE id<>? AND start_ms<? AND end_ms>? LIMIT 1",id,b.end,b.start).toArray()[0];
        if(other)return {error:overlapMessage(other.start_ms,other.end_ms,other.title,other.state)};
        if(!own)this.sql.exec("INSERT INTO bookings (id,start_ms,end_ms,fingerprint,state,title) VALUES (?,?,?,?, 'pending',?)",id,b.start,b.end,hash,b.title);
        return {fresh:!own,confirmed:own?.state==="confirmed"};
      });
      if(claim.error)return response({message:claim.error},409);
      const path="calendars/"+encodeURIComponent(b.calendar)+"/events";
      stage="google-existing";
      const existing=await google(token,path+"/"+id);
      if(existing.ok){
        const j=await existing.json();
        if(j.status==="cancelled"||j.summary!==b.title||j.description!==b.description||j.location!==b.location||Date.parse(j.start?.dateTime)!==b.start||Date.parse(j.end?.dateTime)!==b.end)
          return response({message:"La reserva fue modificada o cancelada fuera del sistema; requiere revisión."},409);
        this.sql.exec("UPDATE bookings SET state='confirmed' WHERE id=?",id);
        return response(j);
      }
      if(existing.status!==404||claim.confirmed)return response({message:"No se pudo confirmar el estado anterior (Google HTTP "+existing.status+"). El horario sigue protegido."},503);
      stage="google-availability";
      let page="";
      do{
        const r=await google(token,path+"?singleEvents=true&showDeleted=false&maxResults=2500&timeMin="+encodeURIComponent(new Date(b.start).toISOString())+"&timeMax="+encodeURIComponent(new Date(b.end).toISOString())+(page?"&pageToken="+encodeURIComponent(page):""));
        if(!r.ok)return response({message:"Google no confirmó disponibilidad (HTTP "+r.status+"). El horario sigue protegido."},503);
        const j=await r.json();
        const conflict=calendarConflictMessage(j.items||[]);
        if(conflict){
          if(claim.fresh)this.sql.exec("DELETE FROM bookings WHERE id=? AND state='pending'",id);
          return response({message:conflict},409);
        }
        page=j.nextPageToken||"";
      }while(page);
      const payload={id,summary:b.title,location:b.location,description:b.description,start:{dateTime:new Date(b.start).toISOString(),timeZone:"America/El_Salvador"},end:{dateTime:new Date(b.end).toISOString(),timeZone:"America/El_Salvador"},reminders:bookingReminders()};
      stage="google-create";
      const r=await google(token,path,"POST",payload);
      if(!r.ok)return response({message:"Google no confirmó la creación (HTTP "+r.status+"). El horario queda protegido; reintenta la misma solicitud."},503);
      const j=await r.json();
      this.sql.exec("UPDATE bookings SET state='confirmed' WHERE id=?",id);
      return response(j,201);
    }catch(e){diagnostic(stage,e);return response({message:"Resultado incierto. Etapa: "+stage+". Revisa la misma reserva antes de repetir.",revision},503)}
    finally{this.active.delete(id)}
  }
}
