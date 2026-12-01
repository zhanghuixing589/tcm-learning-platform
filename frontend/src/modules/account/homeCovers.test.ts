import { expect, it } from 'vitest';
import { buildHomeCovers } from './homeCovers';
import { herbImage } from '../knowledge/herbImages';
import type { KnowledgeSummary } from '../knowledge/api';
const item=(id:string,type='CONCEPT',name='中医概念')=>({id,type,canonicalName:name,title:name} as KnowledgeSummary);

it('gives up to four same-type entries different illustrations without relying on list order',()=>{
 const items=['682','675','668','661'].map(id=>item(id));
 const covers=buildHomeCovers(items);
 expect(new Set(items.map(i=>covers[i.id].src)).size).toBe(4);
 expect(buildHomeCovers([...items].reverse())).toEqual(covers);
 expect(items.every(i=>covers[i.id].label==='主题配图')).toBe(true);
});
it('reuses the exact herb reference image and does not use it for an alias or another type',()=>{
 const herb=item('1','HERB','黄芪'),alias=item('2','HERB','黄芪相关知识'),concept=item('3','CONCEPT','黄芪');
 const covers=buildHomeCovers([herb,alias,concept]);
 expect(covers['1'].src).toBe(herbImage(herb)?.src);
 expect(covers['1'].label).toBe('药材参考图');
 expect(covers['2'].src).not.toBe(covers['1'].src);
 expect(covers['3'].src).not.toBe(covers['1'].src);
});
it('handles older summary-only responses without a canonical name',()=>{
 const result=buildHomeCovers([{id:'1',type:'HERB',title:'知识条目'} as KnowledgeSummary]);
 expect(result['1'].src).toMatch(/home-covers/);
});
