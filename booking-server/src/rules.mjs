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
export function overlapMessage(a,b){
  const format=new Intl.DateTimeFormat("es-SV",{dateStyle:"short",timeStyle:"short",timeZone:"America/El_Salvador"});
  return "Ya hay una reserva protegida de "+format.format(a)+" a "+format.format(b)+".";
}
