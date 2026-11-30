import {test} from "node:test";
import assert from "node:assert/strict";
import {parseInterval,makeBooking,validGeminiRedirect,escapeHtml} from "./tools.mjs";
const a={start:"2027-01-01T08:00:00-06:00",end:"2027-01-01T09:00:00-06:00",origin:"El Tunco",destination:"Aeropuerto",passengers:2};
const now=Date.parse("2026-11-30T00:00:00-06:00");
test("valid interval and deterministic retry",async()=>{
 assert.equal(parseInterval(a,now).end-parseInterval(a,now).start,3600000);
 const b=await makeBooking(a,"a@example.com",now);
 assert.match(b.id,/^[0-9a-f]{32}$/);
 assert.equal(b.id,(await makeBooking(a,"a@example.com",now)).id);
 assert.notEqual(b.id,(await makeBooking(a,"b@example.com",now)).id);
 assert.throws(()=>parseInterval({...a,end:a.start},now));
 assert.throws(()=>parseInterval({...a,start:"2027-02-30T08:00:00-06:00"},now));
 await assert.rejects(()=>makeBooking({...a,passengers:0},"a@example.com",now));
});
test("redirect and escaping",()=>{
 assert.equal(validGeminiRedirect("https://oauth-redirect.googleusercontent.com/r/test"),true);
 for(const u of ["https://evil.example/r/test","https://oauth-redirect.googleusercontent.com.evil.example/r/test","http://oauth-redirect.googleusercontent.com/r/test","https://oauth-redirect.googleusercontent.com/not/test"])assert.equal(validGeminiRedirect(u),false);
 assert.equal(escapeHtml("<x>"),"&lt;x&gt;");
});
