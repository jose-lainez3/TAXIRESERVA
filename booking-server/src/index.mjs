import { DurableObject } from "cloudflare:workers";
import { validBooking, fingerprint, overlapMessage } from "./rules.mjs";
const response=(data,status=200)=>Response.json(data,{status,headers:{"Cache-Control":"no-store"}});
const base="https://www.googleapis.com/calendar/v3/";
async function google(token,path,method="GET",body){
  return fetch(base+path,{method,redirect:"error",signal:AbortSignal.timeout(12000),headers:{Authorization:token,"Content-Type":"application/json"},...(body?{body:JSON.stringify(body)}:{})});
}
async function authorize(token,env){
  let page="",owner=false,calendar=false;
  do {
    const r=await google(token,"users/me/calendarList?maxResults=250&showHidden=true"+(page?"&pageToken="+encodeURIComponent(page):""));
    if(!r.ok)return false;
    const j=await r.json();
    for(const c of j.items||[]){
      if(c.primary&&c.id===env.BOOKING_OWNER)owner=true;
      if(c.id===env.BOOKING_CALENDAR&&["owner","writer"].includes(c.accessRole))calendar=true;
    }
    page=j.nextPageToken||"";
  }while(page);
  return owner&&calendar;
}
export default {
  async fetch(request,env){
    const u=new URL(request.url);
    if(request.method==="GET"&&u.pathname==="/health")return response({service:"TaxiReserva",configured:!!(env.BOOKING_OWNER&&env.BOOKING_CALENDAR)});
    if(request.method!=="POST"||u.pathname!=="/v1/reservations")return response({message:"Ruta no disponible"},404);
    if(!env.BOOKING_OWNER||!env.BOOKING_CALENDAR)return response({message:"Servidor sin configurar"},503);
    const token=request.headers.get("Authorization")||"";
    if(!/^Bearer [^\s]+$/.test(token)||token.length>8192)return response({message:"Autorización Google requerida"},401);
    try{
      if(!await authorize(token,env))return response({message:"Cuenta o calendario no autorizado"},403);
      const raw=await request.text();if(raw.length>20000)return response({message:"Solicitud demasiado grande"},413);
      let b;try{b=JSON.parse(raw)}catch{return response({message:"JSON inválido"},400)}
      if(!validBooking(b,Date.now())||b.calendar!==env.BOOKING_CALENDAR)return response({message:"Datos de reserva o calendario inválidos"},400);
      return await env.BOOKINGS.get(env.BOOKINGS.idFromName("taxireserva")).fetch("https://internal/reserve",{method:"POST",headers:{Authorization:token,"Content-Type":"application/json"},body:JSON.stringify(b)});
    }catch{return response({message:"No se pudo verificar o confirmar la reserva. No utilices otro canal para reintentar."},503)}
  }
};
export class BookingCoordinator extends DurableObject {
  constructor(ctx,env){
    super(ctx,env);this.active=new Set();
    this.sql=ctx.storage.sql;
    this.sql.exec("CREATE TABLE IF NOT EXISTS bookings (id TEXT PRIMARY KEY, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL, fingerprint TEXT NOT NULL, state TEXT NOT NULL CHECK(state IN ('pending','confirmed')))");
    this.sql.exec("CREATE INDEX IF NOT EXISTS bookings_interval ON bookings(start_ms,end_ms)");
  }
  async fetch(request){
    const b=await request.json(),token=request.headers.get("Authorization"),id=b.id,hash=await fingerprint(b);
    if(this.active.has(id))return response({message:"La misma reserva está siendo procesada; revisa la agenda."},425);
    this.active.add(id);
    try{
      const claim=this.ctx.storage.transactionSync(()=>{
        const own=this.sql.exec("SELECT * FROM bookings WHERE id=?",id).toArray()[0];
        if(own&&own.fingerprint!==hash)return {error:"Identificador reutilizado con otros datos"};
        const other=this.sql.exec("SELECT start_ms,end_ms FROM bookings WHERE id<>? AND start_ms<? AND end_ms>? LIMIT 1",id,b.end,b.start).toArray()[0];
        if(other)return {error:overlapMessage(other.start_ms,other.end_ms)};
        if(!own)this.sql.exec("INSERT INTO bookings VALUES (?,?,?,?, 'pending')",id,b.start,b.end,hash);
        return {fresh:!own,confirmed:own?.state==="confirmed"};
      });
      if(claim.error)return response({message:claim.error},409);
      const path="calendars/"+encodeURIComponent(b.calendar)+"/events";
      const existing=await google(token,path+"/"+id);
      if(existing.ok){
        const j=await existing.json();
        if(j.status==="cancelled"||j.summary!==b.title||j.description!==b.description||j.location!==b.location||Date.parse(j.start?.dateTime)!==b.start||Date.parse(j.end?.dateTime)!==b.end)
          return response({message:"La reserva fue modificada o cancelada fuera del sistema; requiere revisión."},409);
        this.sql.exec("UPDATE bookings SET state='confirmed' WHERE id=?",id);
        return response(j);
      }
      if(existing.status!==404||claim.confirmed)return response({message:"No se pudo confirmar el estado anterior. El horario sigue protegido."},503);
      let page="";
      do{
        const r=await google(token,path+"?singleEvents=true&showDeleted=false&maxResults=2500&timeMin="+encodeURIComponent(new Date(b.start).toISOString())+"&timeMax="+encodeURIComponent(new Date(b.end).toISOString())+(page?"&pageToken="+encodeURIComponent(page):""));
        if(!r.ok)return response({message:"Google no confirmó disponibilidad. El horario sigue protegido."},503);
        const j=await r.json();
        if((j.items||[]).some(e=>e.status!=="cancelled")){
          if(claim.fresh)this.sql.exec("DELETE FROM bookings WHERE id=? AND state='pending'",id);
          return response({message:"Ya existe un evento en Google Calendar durante el horario solicitado."},409);
        }
        page=j.nextPageToken||"";
      }while(page);
      const payload={id,summary:b.title,location:b.location,description:b.description,start:{dateTime:new Date(b.start).toISOString(),timeZone:"America/El_Salvador"},end:{dateTime:new Date(b.end).toISOString(),timeZone:"America/El_Salvador"},reminders:{useDefault:false,overrides:[{method:"popup",minutes:30}]}};
      const r=await google(token,path,"POST",payload);
      if(!r.ok)return response({message:"Google no confirmó la creación. El horario queda protegido; reintenta la misma solicitud."},503);
      const j=await r.json();
      this.sql.exec("UPDATE bookings SET state='confirmed' WHERE id=?",id);
      return response(j,201);
    }catch{return response({message:"Resultado incierto. El horario permanece protegido; revisa la misma reserva."},503)}
    finally{this.active.delete(id)}
  }
}
