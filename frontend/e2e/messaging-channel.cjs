const assert=require('node:assert/strict')

// A separate authenticated socket verifies the binding without exposing tokens in test output.
module.exports=async function verifyChannel(page,host,accessToken) {
  const response=await page.request.post(host+'/api/v1/me/messages/socket-ticket',{
    headers:{Authorization:'Bearer '+accessToken,Origin:host}
  })
  assert.equal(response.status(),200)
  assert.match(response.headers()['cache-control'],/no-store/)
  const {ticket}=(await response.json()).data
  const result=await page.evaluate(async key=>{
    const open=()=>new Promise(resolve=>{
      const ws=new WebSocket('ws://'+location.host+'/ws/messages')
      const timeout=setTimeout(()=>{ws.close();resolve('timeout')},6000)
      ws.onopen=()=>ws.send(key)
      ws.onmessage=e=>{
        clearTimeout(timeout)
        if(e.data==='READY') window.probe=ws
        resolve(e.data==='READY'?'ready':'unexpected')
      }
      ws.onclose=()=>{clearTimeout(timeout);resolve('closed')}
    })
    return [await open(),await open()]
  },ticket)
  assert.deepEqual(result,['ready','closed'])
  const logout=await page.request.post(host+'/api/v1/auth/logout',{headers:{Origin:host,'X-CSRF-Token':'1'}})
  assert.equal(logout.ok(),true)
  await page.waitForFunction(()=>window.probe.readyState===WebSocket.CLOSED)
}
