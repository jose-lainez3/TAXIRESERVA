export function validBooking(b,now){
  return !!b&&typeof b==="object"&&/^[0-9a-f]{32}$/.test(b.id)&&typeof b.calendar==="string"&&b.calendar.length<=1024&&
    Number.isSafeInteger(b.start)&&Number.isSafeInteger(b.end)&&b.start>=now&&b.end>b.start&&b.end-b.start<=7*86400000&&b.end<now+2*365*86400000&&
    typeof b.title==="string"&&b.title.startsWith("Viaje | ")&&b.title.length<=500&&
    typeof b.location==="string"&&b.location.length>0&&b.location.length<=1000&&typeof b.description==="string"&&b.description.length<=6000;
}
export async function fingerprint(b){
  const raw=JSON.stringify([b.calendar,b.start,b.end,b.title,b.location,b.description]);
  const digest=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(raw));
  return Array.from(new Uint8Array(digest),v=>v.toString(16).padStart(2,"0")).join("");
}
const dateTime=new Intl.DateTimeFormat("es-SV",{dateStyle:"long",timeStyle:"short",timeZone:"America/El_Salvador"});
function spokenTitle(value){
  return typeof value==="string"?value.replace(/[\u0000-\u001f\u007f]/g," ").replace(/^Viaje\s*\|\s*/i,"Viaje de ").replace(/\s*→\s*/g," a ").trim().slice(0,500):"";
}
export function overlapMessage(a,b,title,state){
  const name=spokenTitle(title)||"Reserva sin título disponible";
  const status=state==="pending"?"Está pendiente de confirmación y conserva el bloqueo.":"El intervalo está ocupado.";
  return name+", desde "+dateTime.format(a)+" hasta "+dateTime.format(b)+". "+status+" No se puede reservar un horario que se solape.";
}
function eventTime(t){
  if(t?.dateTime){const ms=Date.parse(t.dateTime);return Number.isFinite(ms)?dateTime.format(ms):"hora no disponible";}
  if(t?.date)return t.date+" (día completo)";
  return "hora no disponible";
}
export function calendarConflictMessage(events){
  const active=events.filter(e=>e.status!=="cancelled");
  if(!active.length)return "";
  const summaries=active.slice(0,3).map(e=>(spokenTitle(e.summary)||"Evento sin título")+", desde "+eventTime(e.start)+" hasta "+eventTime(e.end));
  return "Ya tienes "+summaries.join("; ")+(active.length>3?"; y otros "+(active.length-3)+" eventos":"")+". Estos eventos ocupan parte o todo el horario solicitado; no se creó la nueva reserva.";
}
export function bookingReminders(){
  return {useDefault:false,overrides:[1440,120,30].map(minutes=>({method:"popup",minutes}))};
}

// Derive identity only from Google's authenticated calendar list, never client input.
export function resolveAccount(calendars,requested,allowlist){
  const principal=calendars.find(c=>c.primary===true&&c.accessRole==="owner"&&typeof c.id==="string"&&c.id.length>0);
  const owned=calendars.some(c=>c.id===requested&&c.accessRole==="owner");
  if(!principal||!owned)return null;
  const account=principal.id.trim().toLowerCase();
  if(!account)return null;
  if(allowlist&&String(allowlist).trim()){
    const allowed=String(allowlist).split(",").map(x=>x.trim().toLowerCase()).filter(Boolean);
    if(!allowed.includes(account))return null;
  }
  return account;
}
export async function accountNamespace(account){
  const hash=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(account));
  return "account-v1:"+Array.from(new Uint8Array(hash),v=>v.toString(16).padStart(2,"0")).join("");
}
