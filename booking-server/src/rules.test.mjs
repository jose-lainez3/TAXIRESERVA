import {test} from "node:test";
import assert from "node:assert/strict";
import {validBooking,fingerprint,resolveAccount,accountNamespace,overlapMessage,calendarConflictMessage,bookingReminders} from "./rules.mjs";
const now=1800000000000;
const b={id:"a".repeat(32),calendar:"calendar@example.com",start:now+3600000,end:now+7200000,title:"Viaje | A → B",location:"A",description:"2 personas"};
test("validation and idempotency payload",async()=>{
  assert.equal(validBooking(b,now),true);
  for(const patch of [{end:b.start},{start:now-1},{id:"invalid"},{title:"Meeting"},{end:now+9*86400000}])assert.equal(validBooking({...b,...patch},now),false);
  assert.equal(await fingerprint(b),await fingerprint({...b}));
  assert.notEqual(await fingerprint(b),await fingerprint({...b,end:b.end+1}));
});

test("independent accounts and ownership boundaries",async()=>{
  const a=[{id:"a@example.com",primary:true,accessRole:"owner"},{id:"a-secondary",accessRole:"owner"},{id:"shared-by-b",accessRole:"writer"}];
  const b=[{id:"b@example.com",primary:true,accessRole:"owner"},{id:"shared-by-b",accessRole:"owner"}];
  assert.equal(resolveAccount(a,"a@example.com"),"a@example.com");
  assert.equal(resolveAccount(a,"a-secondary"),"a@example.com");
  assert.equal(resolveAccount(a,"shared-by-b"),null);
  assert.equal(resolveAccount(a,"b@example.com"),null);
  assert.equal(resolveAccount(b,"shared-by-b"),"b@example.com");
  assert.equal(resolveAccount(a,"a-secondary","B@example.com"),null);
  assert.equal(resolveAccount(a,"a-secondary","A@example.com, B@example.com"),"a@example.com");
  assert.equal(resolveAccount([],"a-secondary"),null);
  assert.notEqual(await accountNamespace("a@example.com"),await accountNamespace("b@example.com"));
  assert.equal(await accountNamespace(resolveAccount(a,"a-secondary")),await accountNamespace(resolveAccount(a,"a@example.com")));
});

test("conflict names, time and reminder offsets",()=>{
  const start=Date.parse("2026-12-01T08:00:00-06:00"),end=start+3600000;
  const info=overlapMessage(start,end,"Viaje | El Tunco → Aeropuerto","confirmed");
  assert.match(info,/El Tunco a Aeropuerto/);
  assert.match(info,/solape/);
  assert.match(overlapMessage(start,end,null,"pending"),/pendiente/);
  assert.equal(calendarConflictMessage([{status:"cancelled"}]),"");
  const external=calendarConflictMessage([{summary:"Viaje | Puerto → San Salvador",start:{dateTime:new Date(start).toISOString()},end:{dateTime:new Date(end).toISOString()}}]);
  assert.match(external,/Puerto a San Salvador/);
  assert.match(external,/no se creó/);
  assert.match(calendarConflictMessage([{start:{date:"2026-12-01"},end:{date:"2026-12-02"}}]),/día completo/);
  assert.deepEqual(bookingReminders(),{useDefault:false,overrides:[{method:"popup",minutes:1440},{method:"popup",minutes:120},{method:"popup",minutes:30}]});
});
