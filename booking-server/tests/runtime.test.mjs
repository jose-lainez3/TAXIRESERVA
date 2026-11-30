import {createRequire} from "node:module";
import {test} from "node:test";
import assert from "node:assert/strict";
import {fileURLToPath} from "node:url";
const require=createRequire(import.meta.url);
const {Miniflare,createFetchMock}=require(process.env.MINIFLARE_PATH||"miniflare");
test("real Worker runtime: SQLite, Google mock, conflict, account isolation",async()=>{
  const fetchMock=createFetchMock();fetchMock.disableNetConnect();
  const pool=fetchMock.get("https://www.googleapis.com");
  const root="/calendar/v3/";
  const accounts=["a@example.com","b@example.com"];
  for(const account of accounts){
    const auth="Bearer "+account;
    pool.intercept({path:/\/calendar\/v3\/users\/me\/calendarList\?/,method:"GET",headers:{authorization:auth}}).reply(200,JSON.stringify({items:[{id:account,primary:true,accessRole:"owner"}]})).persist();
    const events=root+"calendars/"+encodeURIComponent(account)+"/events";
    pool.intercept({path:events+"/"+(account===accounts[0]?"a":"c").repeat(32),method:"GET"}).reply(404,"{}");
    pool.intercept({path:p=>p.startsWith(events+"?"),method:"GET"}).reply(200,'{"items":[]}');
    pool.intercept({path:events,method:"POST"}).reply(200,JSON.stringify({id:(account===accounts[0]?"a":"c").repeat(32),reminders:{useDefault:false,overrides:[{method:"popup",minutes:1440},{method:"popup",minutes:120},{method:"popup",minutes:30}]}}));
  }
  const mf=new Miniflare({modules:true,scriptPath:fileURLToPath(new URL("../src/index.mjs",import.meta.url)),compatibilityDate:"2026-11-30",durableObjects:{BOOKINGS:{className:"BookingCoordinator",useSQLite:true}},fetchMock});
  try{
    const health=await mf.dispatchFetch("http://localhost/health");assert.equal(health.status,200,await health.clone().text());assert.equal((await health.json()).storage,"ok");
    const start=Date.now()+86400000;
    const book=(account,id)=>mf.dispatchFetch("http://localhost/v1/reservations",{method:"POST",headers:{Authorization:"Bearer "+account,"Content-Type":"application/json"},body:JSON.stringify({id:id.repeat(32),calendar:account,start,end:start+3600000,title:"Viaje | A → B",location:"A",description:"2 personas"})});
    const a=await book(accounts[0],"a");assert.equal(a.status,201,await a.clone().text());
    const conflict=await book(accounts[0],"b");assert.equal(conflict.status,409,await conflict.clone().text());assert.match((await conflict.json()).message,/Viaje de A a B/);
    const c=await book(accounts[1],"c");assert.equal(c.status,201,await c.clone().text());
  }finally{await mf.dispose();await fetchMock.close();}
});
