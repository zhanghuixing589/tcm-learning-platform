import { test, expect } from '@playwright/test';
import { readFileSync, mkdirSync, existsSync } from 'node:fs';
test.use({trace:'off'});
test.skip(!existsSync('../runtime/manual-test-accounts.json'),'Requires local manual test account credentials.');
test('topic administration preserves conflicts and archives without exposing the topic picker to ordinary users',async({browser,baseURL})=>{
 test.setTimeout(120000);
 expect(['127.0.0.1','localhost']).toContain(new URL(baseURL!).hostname);
 const accounts=JSON.parse(readFileSync('../runtime/manual-test-accounts.json','utf8').replace(/^\uFEFF/,''));
 const admin=accounts.find((a:any)=>a.username==='demo_admin'||a.role==='ADMIN'||a.roles?.includes('ADMIN'));
 const learner=accounts.find((a:any)=>a.username==='demo_learner'||(a.roles?.includes('LEARNER')&&!a.roles.includes('ADMIN'))||a.role==='LEARNER');
 expect(admin).toBeTruthy();expect(learner).toBeTruthy();mkdirSync('../runtime/community-topics',{recursive:true});
 const a=await browser.newContext({baseURL,viewport:{width:1440,height:1000}}),r=await browser.newContext({baseURL});
 const name='验收话题'+Date.now();let createdId:string|undefined;let currentVersion=0;
 const login=async(context:typeof a,account:any)=>{const response=await context.request.post('/api/v1/auth/login',{data:{username:account.username,password:account.password}});expect(response.status()).toBe(200);return(await response.json()).data;};
 const auth=await login(a,admin),reader=await login(r,learner),headers={Authorization:'Bearer '+auth.accessToken};
 try{
  expect(reader.user.permissions).not.toContain('community:topic:manage');
  expect((await r.request.get('/api/v1/admin/community/topics',{headers:{Authorization:'Bearer '+reader.accessToken}})).status()).toBe(403);
  const page=await a.newPage(),errors:string[]=[];const editor=page.locator('form[aria-label="维护话题"]');page.on('pageerror',e=>errors.push(e.message));
  await page.goto('/admin/community/topics');await expect(page.getByRole('heading',{name:'社区话题管理',exact:true})).toBeVisible();
  await page.locator('.topic-purpose-preview summary').click();await expect(page.locator('.topic-purpose-preview li')).toHaveCount(5);
  await page.getByRole('button',{name:'新建话题',exact:true}).click();await editor.getByLabel('话题名称',{exact:true}).fill(name);
  await page.getByRole('button',{name:'保存话题',exact:true}).click();await expect(page.getByText('话题已保存',{exact:true})).toBeVisible();
  const query=await a.request.get('/api/v1/admin/community/topics',{headers,params:{q:name}});const item=(await query.json()).data.items.find((x:any)=>x.name===name);expect(item).toBeTruthy();createdId=item.id;
  await page.getByRole('button',{name:'新建话题',exact:true}).click();await editor.getByLabel('话题名称',{exact:true}).fill(name);await page.getByRole('button',{name:'保存话题',exact:true}).click();await expect(page.locator('[data-form-error]')).toContainText('已有同名话题');await expect(editor.getByLabel('话题名称',{exact:true})).toHaveValue(name);
  await page.getByRole('button',{name:'编辑话题：'+name,exact:true}).click();await page.getByLabel('简介',{exact:true}).fill('我的说明');
  const remote=await a.request.patch('/api/v1/admin/community/topics/'+createdId,{headers,data:{name,kind:'SUBJECT',description:'远端说明',active:true,sortOrder:0,lockVersion:0}});expect(remote.status()).toBe(200);currentVersion=1;
  await page.getByLabel('允许发布者选择',{exact:true}).uncheck();await page.getByRole('button',{name:'保存话题',exact:true}).click();await expect(page.locator('[data-form-error]')).toContainText('话题已被修改');await expect(page.getByLabel('简介',{exact:true})).toHaveValue('我的说明');
  await page.getByRole('button',{name:'核对最新版本',exact:true}).click();await expect(page.locator('.topic-version-comparison')).toContainText('远端说明');
  await page.getByRole('button',{name:'保留我的输入，采用此版本号',exact:true}).click();await page.getByRole('button',{name:'保存话题',exact:true}).click();await expect(page.getByText('话题已保存',{exact:true})).toBeVisible();currentVersion=2;
  await expect(page.getByRole('row').filter({hasText:name})).toContainText('已归档');
  const publicList=await r.request.get('/api/v1/community/topics',{headers:{Authorization:'Bearer '+reader.accessToken},params:{q:name}});expect((await publicList.json()).data.total).toBe(0);
  const detail=await r.request.get('/api/v1/community/topics/'+createdId,{headers:{Authorization:'Bearer '+reader.accessToken}});expect((await detail.json()).data.active).toBe(false);
  await page.screenshot({path:'../runtime/community-topics/admin-desktop.jpg',fullPage:true});
  for(const width of [1024,768,390]){await page.setViewportSize({width,height:1000});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=document.documentElement.clientWidth)).toBe(true);}
  await page.screenshot({path:'../runtime/community-topics/admin-mobile.jpg',fullPage:true});expect(errors).toEqual([]);
 }finally{
  if(!createdId){const found=await a.request.get('/api/v1/admin/community/topics',{headers,params:{q:name}});if(found.ok())createdId=(await found.json()).data.items.find((x:any)=>x.name===name)?.id;}
  if(createdId){const latest=await a.request.get('/api/v1/community/topics/'+createdId,{headers});if(latest.ok()){const value=(await latest.json()).data;if(value.active)await a.request.patch('/api/v1/admin/community/topics/'+createdId,{headers,data:{name:value.name,kind:value.kind,description:value.description,active:false,sortOrder:value.sortOrder,lockVersion:value.lockVersion??currentVersion}});}}
  await a.close();await r.close();
 }
});
