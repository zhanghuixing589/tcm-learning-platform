import {test,expect,type APIResponse} from '@playwright/test';
import {execFileSync} from 'node:child_process';
import {mkdirSync} from 'node:fs';

test('science submission displays twelve real Chinese medical domains with stable IDs',async({browser,baseURL})=>{
 const admin=await browser.newContext({baseURL}),owner=await browser.newContext({baseURL,viewport:{width:1440,height:1000}}),anonymous=await browser.newContext({baseURL});
 const prefix=`rp_${Date.now()}`,password='Catalog891!',errors:string[]=[],output='../runtime/professional-submission-catalog/browser-evidence';mkdirSync(output,{recursive:true});
 const data=async(r:APIResponse,status=200)=>{expect(r.status()).toBe(status);return(await r.json()).data;};
 try{
  const a=await data(await admin.request.post('/api/v1/auth/register',{data:{username:prefix+'_manager',password,nickname:'目录验收管理'}}),201),o=await data(await owner.request.post('/api/v1/auth/register',{data:{username:prefix+'_target',password,nickname:'目录验收投稿'}}),201);
  execFileSync('python',['e2e/seed-role-permission.py',a.id,o.id,prefix],{windowsHide:true,stdio:'pipe'});
  const ah={Authorization:'Bearer '+(await data(await admin.request.post('/api/v1/auth/login',{data:{username:prefix+'_manager',password}}))).accessToken};
  await data(await admin.request.put('/api/v1/admin/users/'+o.id+'/roles',{headers:ah,data:{roles:['LEARNER','CONTRIBUTOR']}}));
  const oh={Authorization:'Bearer '+(await data(await owner.request.post('/api/v1/auth/login',{data:{username:prefix+'_target',password}}))).accessToken};
  const directory=await data(await owner.request.get('/api/v1/professional/submission-domains',{headers:oh}));
  const names=['中医基础理论','中医临床基础','方剂学','中医诊断学','中医内科学','中医外科学','中医骨伤科学','中医妇科学','中医儿科学','中医五官科学','针灸推拿学','中药学'];
  expect(directory.map((d:{name:string})=>d.name)).toEqual(names);expect((await anonymous.request.get('/api/v1/professional/submission-domains')).status()).toBe(401);
  const p=await owner.newPage();p.on('pageerror',e=>errors.push(e.message));await p.goto('/science/contributions/new');const fields=p.getByRole('group',{name:'补充涉及的专业领域',exact:true});
  await expect(fields.getByRole('checkbox')).toHaveCount(12);for(const name of names)await expect(fields.getByRole('checkbox',{name,exact:true})).toBeVisible();await expect(fields).not.toContainText(/Workflow fixture|P2Synth|ReadingFixture|OtherScope/);
  await fields.getByRole('checkbox',{name:names[0],exact:true}).check();await fields.getByRole('checkbox',{name:names[3],exact:true}).check();expect(await fields.getByRole('checkbox',{name:names[0],exact:true}).inputValue()).toBe(directory[0].id);
  await fields.screenshot({path:output+'/domains-desktop.png'});await p.setViewportSize({width:390,height:844});await expect(fields.getByRole('checkbox',{name:names[3],exact:true})).toBeChecked();expect(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);await fields.screenshot({path:output+'/domains-mobile.png'});expect(errors).toEqual([]);
 }finally{await Promise.all([admin.close(),owner.close(),anonymous.close()]);}
});
