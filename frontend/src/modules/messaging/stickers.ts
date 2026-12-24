import { api } from '../../shared/api/client'
import type { Envelope } from '../../shared/api/types'

export interface Pack {
  id:string
  name:string
  sortOrder:number
  status:'ON'|'OFF'|'BLOCKED'
  version:number
}
export interface Sticker extends Pack {packId:string; favorite:number}
export interface Catalog {packs:Pack[]; items:Sticker[]}
export const stickers={
  async list(admin=false){
    return (await api.http.get<Envelope<Catalog>>(admin?'/admin/stickers':'/me/stickers')).data.data
  },
  favorite:(id:string,enabled:boolean)=>api.http.put('/me/stickers/'+id+'/favorite',null,{params:{enabled}}),
  async image(id:string,admin:boolean,messageId?:string){
    return (await api.http.get<Blob>((admin?'/admin':'/me')+'/stickers/'+id+'/image',
      {responseType:'blob',params:{messageId}})).data
  },
  create:(name:string,sortOrder:number)=>api.http.post('/admin/sticker-packs',{name,sortOrder,status:'OFF'}),
  update:({id,name,sortOrder,status,version}:Pack,pack:boolean)=>
    api.http.put('/admin/'+(pack?'sticker-packs':'stickers')+'/'+id,{name,sortOrder,status,version}),
  upload:(id:string,data:FormData)=>api.http.post('/admin/sticker-packs/'+id+'/stickers',data)
}
