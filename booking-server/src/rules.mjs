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
