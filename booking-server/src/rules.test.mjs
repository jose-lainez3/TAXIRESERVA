import {test} from "node:test";
import assert from "node:assert/strict";
import {validBooking,fingerprint} from "./rules.mjs";
const now=1800000000000;
const b={id:"a".repeat(32),calendar:"calendar@example.com",start:now+3600000,end:now+7200000,title:"Viaje | A → B",location:"A",description:"2 personas"};
test("validation and idempotency payload",async()=>{
  assert.equal(validBooking(b,now),true);
  for(const patch of [{end:b.start},{start:now-1},{id:"invalid"},{title:"Meeting"},{end:now+9*86400000}])assert.equal(validBooking({...b,...patch},now),false);
  assert.equal(await fingerprint(b),await fingerprint({...b}));
  assert.notEqual(await fingerprint(b),await fingerprint({...b,end:b.end+1}));
});
