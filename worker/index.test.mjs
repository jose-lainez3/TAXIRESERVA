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
