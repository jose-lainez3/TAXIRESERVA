import {createRequire} from "node:module";
import {test} from "node:test";
import assert from "node:assert/strict";
import {fileURLToPath} from "node:url";
const require=createRequire(import.meta.url);
const {Miniflare}=require(process.env.MINIFLARE_PATH||"miniflare");
test("real Worker runtime: SQLite, Google mock, conflict, account isolation",async()=>{
  const accounts=["a@example.com","b@example.com"];
  const stored=new Map();
  const calls=[];
  async function outboundService(request){
    const url=new URL(request.url),account=request.headers.get("Authorization")?.replace(/^Bearer /,"");
    calls.push([request.method,url.pathname]);
    if(url.origin!=="https://www.googleapis.com"||!accounts.includes(account))return Response.json({error:"unexpected request"},{status:403});
    if(url.pathname==="/calendar/v3/users/me/calendarList")return Response.json({items:[{id:account,primary:true,accessRole:"owner"}]});
    const path="/calendar/v3/calendars/"+encodeURIComponent(account)+"/events";
    if(url.pathname.startsWith(path+"/")&&request.method==="GET"){
      const event=stored.get(account+":"+url.pathname.slice(path.length+1));
      return event?Response.json(event):Response.json({},{status:404});
    }
    if(url.pathname===path&&request.method==="GET")return Response.json({items:[...stored.entries()].filter(([key])=>key.startsWith(account+":")).map(([,value])=>value)});
    if(url.pathname===path&&request.method==="POST"){
      const event=await request.json();stored.set(account+":"+event.id,event);return Response.json(event,{status:201});
    }
    return Response.json({error:"unexpected route"},{status:404});
  }
  const mf=new Miniflare({modules:true,scriptPath:fileURLToPath(new URL("../src/index.mjs",import.meta.url)),compatibilityDate:"2026-08-06",durableObjects:{BOOKINGS:{className:"BookingCoordinator",useSQLite:true}},outboundService});
  try{
    const health=await mf.dispatchFetch("http://localhost/health");assert.equal(health.status,200,await health.clone().text());assert.equal((await health.json()).storage,"ok");
    const start=Date.now()+86400000;
    const book=(account,id)=>mf.dispatchFetch("http://localhost/v1/reservations",{method:"POST",headers:{Authorization:"Bearer "+account,"Content-Type":"application/json"},body:JSON.stringify({id:id.repeat(32),calendar:account,start,end:start+3600000,title:"Viaje | A → B",location:"A",description:"2 personas"})});
    const a=await book(accounts[0],"a");assert.equal(a.status,201,await a.clone().text());
    const conflict=await book(accounts[0],"b");assert.equal(conflict.status,409,await conflict.clone().text());assert.match((await conflict.json()).message,/Viaje de A a B/);
    const c=await book(accounts[1],"c");assert.equal(c.status,201,await c.clone().text());
    assert.equal(stored.size,2);assert.deepEqual((await c.json()).reminders.overrides.map(x=>x.minutes),[1440,120,30]);
    const retry=await book(accounts[0],"a");assert.equal(retry.status,200,await retry.clone().text());assert.equal(stored.size,2);
    assert.equal(calls.filter(x=>x[0]==="POST").length,2);
  }finally{await mf.dispose();}
});
