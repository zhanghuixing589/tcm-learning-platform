import {ref,watch,onBeforeUnmount,nextTick} from 'vue'
import {api,errorMessage} from '../../shared/api/client'
import type {Envelope} from '../../shared/api/types'

export interface Mark {userId:string;start:number;end:number}
export interface Candidate {id:string;nickname:string;avatarUrl:string|null}

// Keep the selected identity only while its exact source range survives the edit.
export function rebase(marks:Mark[],before:string,after:string){
  if(before===after)return marks
  let prefix=0,suffix=0
  const common=Math.min(before.length,after.length)
  while(prefix<common && before[prefix]===after[prefix])prefix++
  while(suffix<common-prefix && before[before.length-suffix-1]===after[after.length-suffix-1])suffix++
  const delta=after.length-before.length
  return marks.flatMap(m=>m.end<=prefix?[m]:m.start>=before.length-suffix?
    [{...m,start:m.start+delta,end:m.end+delta}]:[])
}

export function useMentions(type:'POST'|'ARTICLE'|'COMMENT',body:()=>string,revision:()=>string|undefined|null){
  const marks=ref<Mark[]>([]),error=ref(''),loading=ref(false)
  let epoch=0
  watch(body,(text,old)=>{marks.value=rebase(marks.value,old,text)},{flush:'sync'})
  watch(revision,async id=>{
    const ticket=++epoch
    marks.value=[]
    loading.value=false
    error.value=''
    await nextTick()
    const original=body()
    if(ticket!==epoch || !id || !original.includes('@'))return
    loading.value=true
    try{
      const rows=(await api.http.get<Envelope<string[]>>('/me/mentions/'+type+'/'+id)).data.data
      if(ticket===epoch)marks.value=[...marks.value,...rebase(rows.flatMap(row=>JSON.parse(row) as Mark[]),original,body())]
    }catch(e){if(ticket===epoch)error.value=errorMessage(e)}
    finally{if(ticket===epoch)loading.value=false}
  },{immediate:true})
  onBeforeUnmount(()=>++epoch)
  function payload(){
    if(loading.value || error.value)throw new Error(error.value || '正在恢复提及，请稍后再试')
    return marks.value.length?{mentions:[...marks.value].sort((a,b)=>a.start-b.start)}:{}
  }
  return {marks,payload,error,loading}
}
