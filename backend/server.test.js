import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createApp} from './server.js';

test('validates input and provider IDs, reuses session cache and handles quota',async t=>{
  let calls=0;
  const server=createApp(async blocks=>{
    calls++;
    if(blocks[0].text==='quota') throw Object.assign(new Error(),{code:429});
    return blocks.map(b=>({id:b.text==='bad'?'unknown':b.id,text:'Bản thử'}));
  }).listen(0,'127.0.0.1');
  await new Promise(resolve=>server.once('listening',resolve));
  t.after(()=>server.close());
  const url='http://127.0.0.1:'+server.address().port;
  const post=(text,session='one')=>fetch(url+'/translate',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({session,blocks:[{id:'a',text}]})});
  assert.equal((await fetch(url+'/health')).status,200);
  assert.equal((await post('')).status,400);
  assert.deepEqual(await (await post('Hello')).json(),{blocks:[{id:'a',text:'Bản thử'}]});
  assert.equal((await post('Hello')).status,200);
  assert.equal(calls,1);
  assert.equal((await post('Hello','two')).status,200);
  assert.equal(calls,2);
  assert.equal((await post('bad')).status,502);
  assert.equal((await post('quota')).status,429);
});
