import { OAuthProvider, authorizationErrorRedirect } from "@cloudflare/workers-oauth-provider";
import { origin,bookingOrigin,tools,parseInterval,makeBooking,validGeminiRedirect,escapeHtml } from "./tools.mjs";
const calendarBase="https://www.googleapis.com/calendar/v3/";
const googleScopes="https://www.googleapis.com/auth/calendar.events https://www.googleapis.com/auth/calendar.calendarlist.readonly";
const json=(v,status=200)=>Response.json(v,{status,headers:{"Cache-Control":"no-store"}});
const simple=(msg,status=400)=>new Response(msg,{status,headers:{"Cache-Control":"no-store","Content-Type":"text/plain; charset=utf-8","X-Frame-Options":"DENY"}});
const cfg=env=>!!(env.GOOGLE_WEB_CLIENT_ID&&env.GOOGLE_WEB_CLIENT_SECRET&&env.OAUTH_KV);
const redirect=(url,headers=new Headers())=>{headers.set("Location",url);headers.set("Cache-Control","no-store");return new Response(null,{status:302,headers})};
async function tokenRequest(env,params){
 const r=await fetch("https://oauth2.googleapis.com/token",{method:"POST",redirect:"error",signal:AbortSignal.timeout(15000),body:new URLSearchParams({...params,client_id:env.GOOGLE_WEB_CLIENT_ID,client_secret:env.GOOGLE_WEB_CLIENT_SECRET})});
 if(!r.ok)throw Error("Google no autorizó el acceso. Vuelve a conectar TaxiReserva.");
 return r.json();
}
async function google(access,path){
 const r=await fetch(calendarBase+path,{headers:{Authorization:"Bearer "+access},redirect:"error",signal:AbortSignal.timeout(15000)});
 if(!r.ok)throw Error("Google Calendar no pudo confirmar la consulta.");
 return r.json();
}
async function primary(access){
 const j=await google(access,"calendars/primary");
 // Resolve owner through the same authenticated calendar list as the booking server.
 let page="";
 do{const l=await google(access,"users/me/calendarList?maxResults=250&showHidden=true"+(page?"&pageToken="+encodeURIComponent(page):""));const p=(l.items||[]).find(c=>c.primary&&c.accessRole==="owner"&&c.id===j.id);if(p)return p.id;page=l.nextPageToken||"";}while(page);
 throw Error("No se encontró el calendario principal propio.");
}
const defaultHandler={async fetch(req,env){
 const u=new URL(req.url);
 if(u.pathname==="/health")return json({service:"TaxiReserva Gemini",configured:cfg(env)});
 if(u.pathname==="/"&&req.method==="GET")return simple("TaxiReserva Gemini — conector de reservas. Consulta /health.",200);
 if(!cfg(env))return simple("Conector sin configurar.",503);
 if(u.origin!==origin)return simple("Origen inválido",400);
 const oauth=env.OAUTH_PROVIDER;
 try{
  if(u.pathname==="/authorize"&&req.method==="GET"){
   const r=await oauth.parseAuthRequest(req);
   if(!validGeminiRedirect(r.redirectUri)||!r.codeChallenge||r.codeChallengeMethod!=="S256")return simple("Cliente no permitido o PKCE ausente.");
   const client=await oauth.lookupClient(r.clientId);
   const consent=await oauth.beginConsent(r);
   const h=new Headers(consent.headers);h.set("Content-Type","text/html; charset=utf-8");h.set("Content-Security-Policy","default-src 'none'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
   return new Response('<!doctype html><html lang="es"><meta charset="utf-8"><title>TaxiReserva</title><h1>Conectar TaxiReserva con Gemini</h1><p>Cliente: '+escapeHtml(client?.clientName||r.clientId)+'</p><p>Destino: '+escapeHtml(r.redirectUri)+'</p><p>Permite consultar disponibilidad y registrar viajes en tu calendario principal con bloqueo centralizado. Puedes desconectar el acceso desde tu cuenta Google.</p><form method="post" action="/authorize"><input type="hidden" name="handle" value="'+escapeHtml(consent.handle)+'"><button name="decision" value="allow">Autorizar</button><button name="decision" value="deny">Cancelar</button></form>',{headers:h});
  }
  if(u.pathname==="/authorize"&&req.method==="POST"){
   const f=await req.formData(),handle=String(f.get("handle")||"");
   if(f.get("decision")!=="allow")return simple("Autorización cancelada.",403);
   const approved=await oauth.approveConsent(req,handle);
   const verifier=crypto.randomUUID()+crypto.randomUUID();
   const {state,headers}=await oauth.beginUpstream(approved.request,{data:{verifier},headers:approved.headers});
   const digest=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(verifier));
   const challenge=btoa(String.fromCharCode(...new Uint8Array(digest))).replace(/\+/g,"-").replace(/\//g,"_").replace(/=+$/,"");
   const googleUrl=new URL("https://accounts.google.com/o/oauth2/v2/auth");
   googleUrl.search=new URLSearchParams({client_id:env.GOOGLE_WEB_CLIENT_ID,redirect_uri:origin+"/google/callback",response_type:"code",scope:googleScopes,access_type:"offline",prompt:"consent select_account",state,code_challenge:challenge,code_challenge_method:"S256"}).toString();
   return redirect(googleUrl.toString(),headers);
  }
  if(u.pathname==="/google/callback"&&req.method==="GET"){
   const {request:original,data,headers}=await oauth.finishUpstream(req);
   if(u.searchParams.has("error")||!u.searchParams.get("code"))return redirect(authorizationErrorRedirect(original,"access_denied"),headers);
   const t=await tokenRequest(env,{grant_type:"authorization_code",code:u.searchParams.get("code"),redirect_uri:origin+"/google/callback",code_verifier:data.verifier});
   if(!t.access_token||!t.refresh_token)return simple("Google no concedió autorización persistente. Intenta conectar nuevamente.",403);
   const account=await primary(t.access_token);
   const {redirectTo}=await oauth.completeAuthorization({request:original,userId:account,metadata:{},scope:["mcp"],props:{account,refreshToken:t.refresh_token}});
   return redirect(redirectTo,headers);
  }
  return simple("Ruta no disponible",404);
 }catch(e){return simple("No se pudo completar la autorización. Vuelve a iniciar la conexión.",400);}
}};
const rpc=(id,result)=>json({jsonrpc:"2.0",id,result});
const err=(id,code,message)=>json({jsonrpc:"2.0",id,error:{code,message}});
const output=(data,isError=false)=>({content:[{type:"text",text:JSON.stringify(data)}],isError});
const apiHandler={async fetch(req,env,ctx){
 if(req.method!=="POST")return simple("Método no permitido",405);
 if(!cfg(env)||!ctx.props?.refreshToken||!ctx.auth?.scope?.includes("mcp"))return simple("Autorización requerida",403);
 const raw=await req.text();if(raw.length>20000)return simple("Solicitud demasiado grande",413);
 let j;try{j=JSON.parse(raw)}catch{return err(null,-32700,"JSON inválido")}
 if(!j||j.jsonrpc!=="2.0"||typeof j.method!=="string")return err(null,-32600,"Solicitud inválida");
 const id=j.id??null;
 if(j.method==="initialize")return rpc(id,{protocolVersion:["2025-03-26","2025-06-18","2025-11-25","2026-07-28"].includes(j.params?.protocolVersion)?j.params.protocolVersion:"2025-11-25",capabilities:{tools:{}},serverInfo:{name:"taxireserva",version:"0.1.0"},instructions:"Gestiona viajes de la cuenta autorizada. Usa crear_reserva para escribir, confirma los datos con el usuario y nunca sustituyas esta herramienta por Google Calendar directo si falla. Fechas en El Salvador (-06:00)."});
 if(j.method.startsWith("notifications/"))return new Response(null,{status:202});
 if(j.method==="ping")return rpc(id,{});
 if(j.method==="tools/list")return rpc(id,{tools});
 if(j.method!=="tools/call")return err(id,-32601,"Método no disponible");
 const name=j.params?.name,a=j.params?.arguments;
 if(!tools.some(t=>t.name===name))return err(id,-32602,"Herramienta desconocida");
 try{
  const {start,end}=parseInterval(a);
  const t=await tokenRequest(env,{grant_type:"refresh_token",refresh_token:ctx.props.refreshToken});
  const access=t.access_token;if(!access)throw Error("Autorización Google no disponible.");
  const account=await primary(access);if(account!==ctx.props.account)throw Error("La cuenta autorizada cambió. Reconecta.");
  if(name==="consultar_disponibilidad"){
   let page="",busy=false;
   do{const x=await google(access,"calendars/"+encodeURIComponent(account)+"/events?singleEvents=true&showDeleted=false&maxResults=2500&timeMin="+encodeURIComponent(new Date(start).toISOString())+"&timeMax="+encodeURIComponent(new Date(end).toISOString())+(page?"&pageToken="+encodeURIComponent(page):""));if((x.items||[]).some(e=>e.status!=="cancelled"))busy=true;page=x.nextPageToken||"";}while(page&&!busy);
   return rpc(id,output({available:!busy,preliminary:true,message:busy?"Ya existe un evento en ese horario. Solicita otro horario.":"No hay coincidencias visibles en el calendario principal; el servidor validará nuevamente antes de guardar."}));
  }
  const b=await makeBooking(a,account);
  const r=await fetch(bookingOrigin+"/v1/reservations",{method:"POST",redirect:"error",signal:AbortSignal.timeout(60000),headers:{Authorization:"Bearer "+access,"Content-Type":"application/json"},body:JSON.stringify(b)});
  const result=await r.json();
  if(!r.ok)return rpc(id,output({created:false,conflict:r.status===409,message:result.message||"No se confirmó la reserva. No uses otro canal."},true));
  if(result.id!==b.id)throw Error("No se confirmó la reserva.");
  return rpc(id,output({created:true,message:"Reserva confirmada por TaxiReserva.",title:b.title,start:a.start,end:a.end}));
 }catch(e){return rpc(id,output({created:false,message:e instanceof Error?e.message:"No se confirmó la operación. No uses Google Calendar directo."},true))}
}};
export default new OAuthProvider({apiRoute:"/mcp",apiHandler,defaultHandler,authorizeEndpoint:"/authorize",tokenEndpoint:"/oauth/token",clientRegistrationEndpoint:"/oauth/register",scopesSupported:["mcp"],requiredScopes:["mcp"],resourceMetadata:{resource:origin+"/mcp",authorization_servers:[origin]}});
