import { ref } from 'vue'

export const draftVersion=ref(0)
const key=(actor:string,id:string)=>'dm:draft:'+actor+':'+id

export function draftFor(actor:string,id:string) {
  try { return localStorage.getItem(key(actor,id)) || '' }
  catch { return '' }
}
export function saveDraft(actor:string,id:string,body:string) {
  try {
    if(body) localStorage.setItem(key(actor,id),body)
    else localStorage.removeItem(key(actor,id))
    draftVersion.value++
    return true
  } catch { return false }
}
