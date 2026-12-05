import {test,expect,type BrowserContext} from '@playwright/test';
import {execFileSync} from 'node:child_process';
import {randomUUID} from 'node:crypto';

test('P6 legacy ARTICLE history stays readable while general and medical claims and decisions are paused',async({browser,baseURL})=>{
 const manager=await browser.newContext({baseURL}),author=await browser.newContext({baseURL}),reviewer=await browser.newContext({baseURL});
 const prefix=`rp_${Date.now()}`,password='P6Pause891!';
 try {
  const register=async(ctx:BrowserContext,suffix:string)=>{const username=`${prefix}_${suffix}`;const r=await ctx.request.post('/api/v1/auth/register',{data:{username,password,nickname:'P6合成过渡验收'}});expect(r.status()).toBe(201);return{id:String((await r.json()).data.id),username};};
  const a=await register(manager,'manager'),o=await register(author,'target'),r=await register(reviewer,'reviewer');
  execFileSync('python',['e2e/seed-role-permission.py',a.id,o.id,prefix],{windowsHide:true,stdio:'pipe'});
  execFileSync('python',['e2e/seed-legacy-article.py',r.id,o.id,prefix],{windowsHide:true,stdio:'pipe'});
  const login=async(ctx:BrowserContext,name:string)=>{const response=await ctx.request.post('/api/v1/auth/login',{data:{username:name,password}});expect(response.status()).toBe(200);return{Authorization:`Bearer ${(await response.json()).data.accessToken}`};};
  const ah=await login(manager,a.username);
  expect((await manager.request.put(`/api/v1/admin/users/${o.id}/roles`,{headers:ah,data:{roles:['CONTRIBUTOR']}})).status()).toBe(200);
  const oh=await login(author,o.username),rh=await login(reviewer,r.username);
  const createSection=await manager.request.post('/api/v1/admin/community/sections',{headers:{...ah,'Idempotency-Key':randomUUID()},data:{name:`${prefix} article`,code:`${prefix}-article`,description:'仅本轮合成夹具',rulesText:'不修改已有分区',sortOrder:0}});expect(createSection.status()).toBe(201);const section=(await createSection.json()).data;
  const page=await reviewer.newPage();const errors:string[]=[];page.on('pageerror',e=>errors.push(e.message));
  for(const body of ['一般生活记录，仅为合成验收。','用药剂量和安全性声明，仅为合成测试，不构成医学内容。']){
   const create=await author.request.post('/api/v1/me/articles',{headers:{...oh,'Idempotency-Key':randomUUID()},data:{title:`${prefix} paused`,body,sectionId:String(section.id)}});expect(create.status()).toBe(201);
   const draft=(await create.json()).data;
   const submit=await author.request.post(`/api/v1/me/articles/${draft.id}/submit`,{headers:{...oh,'Idempotency-Key':randomUUID()},data:{baseRevisionId:draft.revisionId,lockVersion:draft.lockVersion}});expect(submit.status()).toBe(200);
   const located=JSON.parse(execFileSync('python',['e2e/seed-legacy-article.py',r.id,o.id,prefix,String(draft.revisionId)],{windowsHide:true,encoding:'utf8'}));
   const path=`/api/v1/reviews/${located.taskId}`;
   expect((await reviewer.request.get(path,{headers:rh})).status()).toBe(200);
   expect((await reviewer.request.post(`${path}/claim`,{headers:rh,data:{lockVersion:0}})).status()).toBe(409);
   for(const decision of ['APPROVED','REJECTED'])expect((await reviewer.request.post(`${path}/decisions`,{headers:rh,data:{lockVersion:0,decision,note:'P6 pause must reject this old authority'}})).status()).toBe(409);
   const unchanged=(await (await reviewer.request.get(path,{headers:rh})).json()).data;expect(unchanged.status).toBe('PENDING');expect(unchanged.lockVersion).toBe(0);expect(unchanged.reviewerId).toBeNull();
   await page.goto(`/reviews/${located.taskId}`);await expect(page.getByRole('status').filter({hasText:'旧文章审核已暂停'})).toBeVisible();await expect(page.getByRole('button',{name:'领取审核任务',exact:true})).toHaveCount(0);await expect(page.getByRole('button',{name:'确认审核结论',exact:true})).toHaveCount(0);
  }
  expect(errors).toEqual([]);
 }finally{await Promise.allSettled([manager.close(),author.close(),reviewer.close()]);}
});
