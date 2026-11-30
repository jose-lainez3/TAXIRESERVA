export const origin="https://taxireserva-gemini.laineztaxi.workers.dev";
export const bookingOrigin="https://taxireserva-bookings.laineztaxi.workers.dev";
const dateSchema={type:"string",description:"Fecha y hora ISO 8601 con zona -06:00 de El Salvador. Ejemplo 2026-12-01T08:00:00-06:00"};
const interval={start:dateSchema,end:dateSchema};
const text=(description,maxLength=200)=>({type:"string",description,minLength:1,maxLength});
export const tools=[
 {name:"consultar_disponibilidad",description:"Consulta el calendario principal de TaxiReserva para un intervalo. Resultado preliminar; la creación verifica nuevamente y bloquea solicitudes simultáneas.",inputSchema:{type:"object",properties:interval,required:["start","end"],additionalProperties:false},annotations:{readOnlyHint:true,openWorldHint:true}},
 {name:"crear_reserva",description:"Registra un viaje únicamente mediante TaxiReserva. Usa cuando el usuario haya confirmado origen, destino, fecha y horario. Si hay conflicto no crea nada. No uses Google Calendar directo como alternativa.",inputSchema:{type:"object",properties:{...interval,origin:text("Origen"),destination:text("Destino"),passengers:{type:"integer",minimum:1,maximum:100},price:{type:"number",minimum:0,maximum:100000,description:"Tarifa USD; omitir si no se conoce"},notes:{type:"string",maxLength:1000}},required:["start","end","origin","destination","passengers"],additionalProperties:false},annotations:{readOnlyHint:false,destructiveHint:false,idempotentHint:true,openWorldHint:true}}
];
export function parseInterval(a,now=Date.now()){
 if(!a||typeof a.start!=="string"||typeof a.end!=="string"||![a.start,a.end].every(x=>/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}-06:00$/.test(x)))throw Error("Indica inicio y fin ISO 8601 con zona -06:00.");
 const start=Date.parse(a.start),end=Date.parse(a.end);
 if(!Number.isSafeInteger(start)||!Number.isSafeInteger(end)||start<now||end<=start||end-start>7*86400000||end>=now+2*365*86400000)throw Error("El intervalo debe ser futuro y válido.");
 // Reject dates normalized by Date.parse, e.g. February 30.
 for(const [raw,ms] of [[a.start,start],[a.end,end]])if(new Date(ms-21600000).toISOString().slice(0,19)!==raw.slice(0,19))throw Error("Fecha inválida.");
 return {start,end};
}
export async function makeBooking(a,calendar,now=Date.now()){
 const {start,end}=parseInterval(a,now);
 const clean=(s,n)=>typeof s==="string"&&s.trim().length>0&&s.length<=n?s.trim():null;
 const o=clean(a.origin,200),d=clean(a.destination,200);
 if(!o||!d||!Number.isInteger(a.passengers)||a.passengers<1||a.passengers>100||(a.price!==undefined&&(!Number.isFinite(a.price)||a.price<0||a.price>100000))||(a.notes!==undefined&&(typeof a.notes!=="string"||a.notes.length>1000)))throw Error("Completa origen, destino y pasajeros; revisa tarifa y notas.");
 const b={calendar,start,end,title:"Viaje | "+o+" → "+d,location:o,description:"Origen: "+o+"\nDestino: "+d+"\nPasajeros: "+a.passengers+"\nTarifa: "+(a.price===undefined?"Pendiente":"$"+a.price)+(a.notes?"\nNotas: "+a.notes.trim():"")};
 const hash=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(JSON.stringify(b)));
 return {...b,id:Array.from(new Uint8Array(hash).slice(0,16),x=>x.toString(16).padStart(2,"0")).join("")};
}
export function validGeminiRedirect(raw){
 try{const u=new URL(raw);return u.protocol==="https:"&&!u.port&&!u.username&&!u.password&&!u.hash&&["oauth-redirect.googleusercontent.com","oauth-redirect-sandbox.googleusercontent.com","oauth-redirect-test.googleusercontent.com"].includes(u.hostname)&&/^\/[ra]\/[^/]+/.test(u.pathname)}catch{return false}
}
export function escapeHtml(s){return String(s??"").replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]))}
