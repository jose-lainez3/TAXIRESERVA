import test from 'node:test';
import assert from 'node:assert/strict';
import worker from './index.mjs';
const request=(body={mode:'chat',message:'Hola',assistantName:'Evita'})=>new Request('https://test.example/',{method:'POST',headers:{Authorization:'Bearer test'},body:JSON.stringify(body)});
test('health and missing token',async()=>{
 const health=await worker.fetch(new Request('https://test.example/health'),{AI:{}});
 assert.equal((await health.json()).configured,false);
 assert.equal((await worker.fetch(request(),{})).status,503);
});
test('primary model, personality and no reasoning exposed',async()=>{
 const response=await worker.fetch(request(),{APP_ACCESS_TOKEN:'test',AI:{run:async(model,input)=>{
 assert.equal(model,'@cf/zai-org/glm-4.7-flash');assert.match(input.messages[0].content,/Evita/);
 return {choices:[{message:{content:'<think>internal</think> Buenos días.'}}]};
 }}});
 assert.deepEqual(await response.json(),{status:'answer',answer:'Buenos días.',provider:'GLM-4.7-Flash'});
});
test('fallback on empty answer',async()=>{
 let calls=0;const response=await worker.fetch(request(),{APP_ACCESS_TOKEN:'test',AI:{run:async()=>++calls===1?{}:{response:'Aquí estoy.'}}});
 assert.equal(calls,2);assert.equal((await response.json()).provider,'Llama-3.1-8B');
});
test('daily quota does not trigger another inference',async()=>{
 let calls=0;const response=await worker.fetch(request(),{APP_ACCESS_TOKEN:'test',AI:{run:async()=>{calls++;throw Error('3036: daily free allocation');}}});
 assert.equal(calls,1);assert.equal(response.status,429);assert.equal((await response.json()).code,'QUOTA');
});

import { AssistantQuota } from './index.mjs';
test('managed endpoint fails closed without service configuration',async()=>{
 const req=new Request('https://test.example/v1/assistant',{method:'POST',body:JSON.stringify({mode:'chat',message:'Hola'})});
 assert.equal((await worker.fetch(req,{})).status,503);
});
test('managed endpoint rejects missing Google authorization even with legacy token',async()=>{
 const req=new Request('https://test.example/v1/assistant',{method:'POST',body:JSON.stringify({mode:'chat',message:'Hola'})});
 const r=await worker.fetch(req,{GEMINI_API_KEY:'fake',GEMINI_MODEL:'fake',AI_RATE:{},AI_QUOTA:{},APP_ACCESS_TOKEN:'test'});
 assert.equal(r.status,401);assert.equal((await r.json()).code,'GOOGLE_AUTH');
});
test('managed quota limits an account to 30 daily requests',async()=>{
 let saved;const quota=new AssistantQuota({storage:{transaction:async fn=>fn({get:async()=>saved,put:async(k,v)=>{saved=v;}})}});
 const claim=()=>quota.fetch(new Request('https://internal/claim',{method:'POST',body:JSON.stringify({account:'a'.repeat(64)})}));
 for(let i=0;i<30;i++)assert.equal((await claim()).status,200);
 const r=await claim();assert.equal(r.status,429);assert.equal((await r.json()).code,'ACCOUNT_QUOTA');
});
test('managed requests use Gemini, not Workers AI, and do not forward Google token',async(t)=>{
 const original=globalThis.fetch;t.after(()=>{globalThis.fetch=original;});
 let calls=0;globalThis.fetch=async(url,opts)=>{
  calls++;
  if(url.startsWith('https://www.googleapis.com/')){assert.equal(opts.headers.Authorization,'Bearer google-test');return Response.json({items:[{id:'test@example.com',primary:true}]});}
  assert.match(url,/generativelanguage.googleapis.com/);assert.equal(opts.headers['x-goog-api-key'],'secret');assert.equal(opts.headers.Authorization,undefined);assert.doesNotMatch(opts.body,/google-test|test@example.com/);return Response.json({candidates:[{content:{parts:[{text:'Hola desde Gemini'}]}}]});
 };
 const env={GEMINI_API_KEY:'secret',GEMINI_MODEL:'test-model',AI_RATE:{limit:async()=>({success:true})},AI_QUOTA:{idFromName:()=>1,get:()=>({fetch:async()=>Response.json({ok:true})})},AI_PROVIDER:'cloudflare'};
 const r=await worker.fetch(new Request('https://test.example/v1/assistant',{method:'POST',headers:{Authorization:'Bearer google-test'},body:JSON.stringify({mode:'chat',message:'Hola'})}),env);
 assert.equal(r.status,200);assert.equal((await r.json()).provider,'Gemini');assert.equal(calls,2);
});
