import { test, expect } from '@playwright/test';
import { readFileSync, existsSync, mkdirSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
test.use({trace:'off',actionTimeout:15000,navigationTimeout:30000});
test.skip(!existsSync('../runtime/manual-test-accounts.json'),'Requires local manual test accounts.');
test('tags persist through publishing, topic aggregation, purpose filtering and article drafts', async ({browser,baseURL})=>{
 test.setTimeout(180000);
 expect(['127.0.0.1','localhost']).toContain(new URL(baseURL!).hostname);
 const accounts=JSON.parse(readFileSync('../runtime/manual-test-accounts.json','utf8').replace(/^\uFEFF/,''));
 const learner=accounts.find((a:any)=>a.username==='demo_learner'||a.role==='LEARNER');
 const writer=accounts.find((a:any)=>a.username==='demo_contributor'||a.role==='CONTRIBUTOR');
 expect(learner).toBeTruthy();expect(writer).toBeTruthy();
 const context=await browser.newContext({baseURL,viewport:{width:1440,height:1000}}), writing=await browser.newContext({baseURL,viewport:{width:1440,height:1000}});
 let resource:string|undefined, draft:string|undefined, owner:string|undefined;
 const login=async(c:typeof context,a:any)=>(await (await c.request.post('/api/v1/auth/login',{data:{username:a.username,password:a.password}})).json()).data;
 try {
  const auth=await login(context,learner),author=await login(writing,writer); owner=auth.user.id;
  const headers={Authorization:'Bearer '+auth.accessToken},writerHeaders={Authorization:'Bearer '+author.accessToken};
  const directory=await context.request.get('/api/v1/community/topics',{headers,params:{q:'黄芪'}});
  const topic=(await directory.json()).data.items.find((t:any)=>t.name==='黄芪');expect(topic).toBeTruthy();
  const page=await context.newPage(),errors:string[]=[];page.on('pageerror',error=>errors.push(error.message));
  const title='TAG_UI_'+Date.now();
  await page.goto('/community/posts/new',{waitUntil:'domcontentloaded'});
  await expect(page.getByRole('combobox',{name:'讨论分区',exact:true})).toBeVisible();
  console.log('Discussion ready; exact-label matches='+await page.getByLabel('讨论分区',{exact:true}).count());
  await page.getByRole('combobox',{name:'讨论分区',exact:true}).selectOption({label:'知识讨论'});
  await page.getByRole('button',{name:'#黄芪',exact:true}).click();
  await page.getByLabel('标题（必填）',{exact:true}).fill(title);await page.getByLabel('正文（必填）',{exact:true}).fill('仅用于话题前台闭环验收，测试完成后停用。');
  const publishedResponse=page.waitForResponse(response=>response.url().endsWith('/api/v1/posts')&&response.request().method()==='POST'&&response.status()===201);
  await page.getByRole('button',{name:'发布讨论',exact:true}).click();resource=(await(await publishedResponse).json()).data.id;await page.waitForURL(/\/community\/posts\/\d+$/);
  console.log('Discussion published with tags.');
  await page.reload({waitUntil:'domcontentloaded'});await page.getByRole('navigation',{name:'内容话题',exact:true}).getByRole('link',{name:'#黄芪',exact:true}).click();
  await expect(page.getByRole('heading',{name:'# 黄芪',exact:true})).toBeVisible();await expect(page.getByRole('link',{name:title,exact:true})).toBeVisible();
  const tabs=page.getByRole('navigation',{name:'话题内发布目的'});await tabs.getByRole('link',{name:'学习心得',exact:true}).click();await expect(page.getByRole('link',{name:title,exact:true})).toHaveCount(0);
  await tabs.getByRole('link',{name:'全部',exact:true}).click();await expect(page.getByRole('link',{name:title,exact:true})).toBeVisible();
  mkdirSync('../runtime/community-tags',{recursive:true});await page.screenshot({path:'../runtime/community-tags/topic-desktop.jpg',fullPage:true});
  await page.setViewportSize({width:390,height:900});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=document.documentElement.clientWidth)).toBe(true);await page.screenshot({path:'../runtime/community-tags/topic-mobile.jpg',fullPage:true});
  await page.getByRole('link',{name:'在此话题下讨论',exact:true}).click();await expect(page.getByRole('button',{name:'移除话题：黄芪',exact:true})).toBeVisible();
  console.log('Topic filtering and responsive checks passed.');
  const editor=await writing.newPage();await editor.goto('/account/articles/new?topic='+topic.id,{waitUntil:'domcontentloaded'});
  await expect(editor.getByRole('button',{name:'移除话题：黄芪',exact:true})).toBeVisible();await editor.getByLabel('标题（必填）',{exact:true}).fill('TAG_UI_文章草稿'+Date.now());
  await editor.getByLabel('正文（必填）',{exact:true}).fill('保存在服务器的标签草稿。');
  const draftResponse=editor.waitForResponse(response=>response.url().endsWith('/api/v1/me/articles')&&response.request().method()==='POST'&&response.status()===201);
  await editor.getByRole('button',{name:'保存草稿',exact:true}).first().click();draft=(await(await draftResponse).json()).data.id;await editor.waitForURL(/\/account\/articles\/\d+$/);
  await editor.reload({waitUntil:'domcontentloaded'});await expect(editor.getByRole('button',{name:'移除话题：黄芪',exact:true})).toBeVisible();
  const saved=await writing.request.get('/api/v1/me/articles/'+draft,{headers:writerHeaders});expect((await saved.json()).data.latestRevision.topics.map((t:any)=>t.id)).toContain(topic.id);
  await editor.screenshot({path:'../runtime/community-tags/editor-desktop.jpg',fullPage:true});
  expect(errors).toEqual([]);
 } finally {
  if(resource&&owner)execFileSync('python',['e2e/cleanup-topic-post.py',resource,owner]);
  if(draft){const auth=await login(writing,writer);const headers={Authorization:'Bearer '+auth.accessToken};const result=await writing.request.get('/api/v1/me/articles/'+draft,{headers});if(result.ok()){const value=(await result.json()).data;if(value.revisionState==='DRAFT'&&!value.publishedRevisionId)await writing.request.delete('/api/v1/me/articles/'+draft,{headers,params:{baseRevisionId:value.revisionId,lockVersion:value.lockVersion}});}}
  await Promise.allSettled([context.close(),writing.close()]);
 }
});
