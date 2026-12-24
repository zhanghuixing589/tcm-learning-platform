import { inject, onScopeDispose, provide, shallowRef, watch, type InjectionKey, type Ref } from 'vue'
import { isAxiosError } from 'axios'
import { directApi, type Change, type Summary, type Delta } from './directApi'

type Listener=(changes:Change[] | null)=>Promise<void>
const key:InjectionKey<{summary:Ref<Summary|null>; listeners:Set<Listener>; refresh:()=>void}>=Symbol('sync')
export const badge=(n:number)=>n>99?'99+':String(n)

export function continuous(cursor:string,page:Delta) {
  let expected=BigInt(cursor)
  for(const item of page.events) if(BigInt(item.userSeq)!==++expected) return false
  return expected===BigInt(page.nextCursor) && expected<=BigInt(page.snapshotVersion)
    && page.hasMore===(expected<BigInt(page.snapshotVersion)) && (!page.hasMore || page.events.length>0)
}

export function useUpdates(fn?:Listener) {
  const state=inject(key,null)
  if(state && fn) {
    state.listeners.add(fn)
    onScopeDispose(()=>state.listeners.delete(fn))
  }
  return {connected:!!state,summary:state?.summary??shallowRef<Summary|null>(null),refresh:()=>state?.refresh()}
}

export function provideUpdates(enabled:Ref<boolean|null>,actor:()=>string|undefined) {
  const summary=shallowRef<Summary|null>(null), listeners=new Set<Listener>()
  let refresh:()=>void=()=>{}
  provide(key,{summary,listeners,refresh:()=>refresh()})
  watch([enabled,actor],([active,user],_,cleanup)=>{
    summary.value=null
    if(!active || !user) return
    let stopped=false,running=false,queued=false,attempt=0,cursor:string|undefined
    let ws:WebSocket|undefined,retry=0,last=0,reconcile=0
    async function update() {
      if(stopped) return
      if(running) {queued=true;return}
      running=true
      try {
        do {
          queued=false
          let changes:Change[]|null=null, next:string|undefined
          if(cursor!==undefined) {
            try {
              const page=await directApi.sync(cursor)
              if(stopped) return
              if(continuous(cursor,page)) {
                changes=page.events
                next=page.nextCursor
                queued ||= page.hasMore
              }
            } catch(e) {
              if(!isAxiosError(e) || e.response?.status!==410) throw e
            }
          }
          if(stopped) return
          const snapshot=await directApi.summary()
          if(stopped || BigInt(snapshot.version)<BigInt(next??'0') ||
             (summary.value && BigInt(snapshot.version)<BigInt(summary.value.version))) return
          if(summary.value?.notificationCount!==snapshot.notificationCount && changes?.length===0)
            window.dispatchEvent(new Event('notifications-changed'))
          summary.value=snapshot
          if(!changes || changes.length) {
            if(!changes || changes.some(e=>e.type.startsWith('NOTIFICATION') || e.type==='SETTINGS_CHANGED'))
              window.dispatchEvent(new Event('notifications-changed'))
            await Promise.all([...listeners].map(fn=>fn(changes)))
          }
          cursor=next??snapshot.version
        } while(queued && !stopped)
      } catch {
        // Busy views and network failures must not advance a partially applied page.
        if(!stopped) {
          window.clearTimeout(reconcile)
          reconcile=window.setTimeout(update,2500)
        }
      }
      finally { running=false }
    }
    refresh=()=>void update()
    function reconnect() {
      if(stopped) return
      const delay=Math.min(30000,1000*2**Math.min(5,attempt++)+Math.random()*400)
      retry=window.setTimeout(connect,delay)
    }
    async function connect() {
      if(stopped) return
      try {
        const grant=await directApi.ticket()
        if(stopped) return
        const socket=ws=new WebSocket((location.protocol==='https:'?'wss:':'ws:')+'//'+location.host+'/ws/messages')
        last=Date.now()
        socket.onopen=()=>{if(!stopped) socket.send(grant.ticket)}
        socket.onmessage=event=>{
          if(stopped || socket!==ws) return
          last=Date.now()
          if(event.data==='READY') attempt=0
          if(event.data!=='PONG') void update()
        }
        socket.onclose=()=>{if(socket===ws){ws=undefined;reconnect()}}
      } catch {reconnect()}
    }
    function resume() { if(!document.hidden) void update() }
    const poll=window.setInterval(()=>{
      if(ws?.readyState!==WebSocket.OPEN) resume()
    },10000)
    const beat=window.setInterval(()=>{
      if(ws && Date.now()-last>=90000) ws.close()
      else if(ws?.readyState===WebSocket.OPEN) ws.send('PING')
      resume()
    },30000)
    window.addEventListener('online',resume)
    window.addEventListener('focus',resume)
    document.addEventListener('visibilitychange',resume)
    cleanup(()=>{
      stopped=true
      refresh=()=>{}
      window.clearTimeout(retry)
      window.clearTimeout(reconcile)
      window.clearInterval(beat)
      window.clearInterval(poll)
      window.removeEventListener('online',resume)
      window.removeEventListener('focus',resume)
      document.removeEventListener('visibilitychange',resume)
      ws?.close()
    })
    void update()
    void connect()
  },{immediate:true,flush:'sync'})
  return summary
}
