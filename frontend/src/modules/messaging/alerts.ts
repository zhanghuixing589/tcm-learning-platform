import type {Settings} from './directApi'

export function quiet(settings:Settings,now=new Date()){
  const o=settings.options
  if(!o || o.quietMode==='OFF')return false
  if(o.quietMode==='ALWAYS')return true
  if(o.quietMode!=='DAILY')return Date.parse(settings.quietUntil??'')>now.getTime()
  const time=new Intl.DateTimeFormat('en-GB',{hour:'2-digit',minute:'2-digit',timeZone:'Asia/Shanghai'}).format(now)
  return o.quietStart<o.quietEnd ? time>=o.quietStart && time<o.quietEnd
    : time>=o.quietStart || time<o.quietEnd
}

// Keep identifiers only. A Web Lock serializes claims by same-origin tabs.
export async function claim(actor:string,event:string){
  const key='dm:alerts:'+actor
  function take(){
    try{
      const recent:string[]=JSON.parse(localStorage.getItem(key)??'[]')
      if(recent.includes(event))return false
      localStorage.setItem(key,JSON.stringify([...recent.slice(-199),event]))
      return true
    }catch{return document.hasFocus()}
  }
  if(navigator.locks)return navigator.locks.request(key,take)
  return document.hasFocus() && take()
}
