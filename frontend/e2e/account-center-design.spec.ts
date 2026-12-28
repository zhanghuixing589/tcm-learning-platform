import { test, expect } from "@playwright/test";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
test.use({trace:"off",actionTimeout:15000});
test.skip(!existsSync("../runtime/manual-test-accounts.json"),"Requires local manual accounts.");
test("private management and public profile share existing functions without leaking private data",async({browser,baseURL})=>{
 test.setTimeout(180000);expect(["127.0.0.1","localhost"]).toContain(new URL(baseURL!).hostname);
 const account=JSON.parse(readFileSync("../runtime/manual-test-accounts.json","utf8").replace(/^\uFEFF/,"")).find((a:any)=>a.username==='demo_learner'||a.role==='LEARNER');
 const context=await browser.newContext({baseURL,viewport:{width:1440,height:1000}});const output='../runtime/account-boundaries';mkdirSync(output,{recursive:true});
 try{
  const login=await context.request.post('/api/v1/auth/login',{data:{username:account.username,password:account.password}});expect(login.ok()).toBe(true);
  const auth=(await login.json()).data,headers={Authorization:'Bearer '+auth.accessToken};const page=await context.newPage(),errors:string[]=[],privateRequests:string[]=[];
  page.on('pageerror',e=>errors.push(e.message));page.on('request',r=>{if(new URL(r.url()).pathname.includes('/users/')&&new URL(r.url()).pathname.endsWith('/publications'))privateRequests.push(r.url());});
  await page.goto('/account',{waitUntil:'domcontentloaded'});
  await expect(page.getByRole('tab',{name:'我的收藏',exact:true})).toHaveAttribute('aria-selected','true');await expect(page.locator('#library-panel')).toHaveAttribute('aria-busy','false');
  await expect(page.locator('.profile-hero,.account-shortcuts,.account-learning-panel,.profile-stats')).toHaveCount(0);expect(privateRequests).toEqual([]);
  for(const label of ['浏览历史','我的发表','我的点赞','我的收藏']){await page.getByRole('tab',{name:label,exact:true}).click();await expect(page.locator('#library-panel')).toHaveAttribute('aria-busy','false');}
  await page.getByRole('searchbox',{name:'搜索当前列表',exact:true}).fill('不存在的个人关键词_63719');await page.getByRole('button',{name:'搜索',exact:true}).click();
  await expect(page.getByRole('heading',{name:'没有找到匹配的结果',exact:true})).toBeVisible();await page.reload({waitUntil:'domcontentloaded'});await expect(page.getByRole('searchbox',{name:'搜索当前列表',exact:true})).toHaveValue('不存在的个人关键词_63719');
  await page.getByRole('button',{name:'清除筛选',exact:true}).click();await page.getByRole('tab',{name:'我的收藏',exact:true}).press('ArrowDown');await expect(page.getByRole('tab',{name:'浏览历史',exact:true})).toBeFocused();
  await page.getByRole('link',{name:'我的圈子',exact:true}).click();await expect(page.getByRole('heading',{name:'我的圈子',exact:true})).toBeVisible();await expect(page.locator('section[aria-label="我的圈子"]')).toHaveAttribute('aria-busy','false');
  await page.getByRole('link',{name:'贡献资格',exact:true}).click();await expect(page.locator('#identity-permissions')).toHaveAttribute('aria-busy','false');
  await page.getByRole('link',{name:'个人资料',exact:true}).click();await expect(page.getByRole('heading',{name:'个人资料',exact:true})).toBeVisible();await expect(page.getByRole('button',{name:'保存资料',exact:true})).toBeVisible();
  const original=await page.getByLabel('昵称',{exact:true}).inputValue();await page.getByLabel('昵称',{exact:true}).fill(original+'临时未保存');
  page.once('dialog',dialog=>dialog.dismiss());await page.getByRole('tab',{name:'我的收藏',exact:true}).click();await expect(page).toHaveURL(/section=profile/);await expect(page.getByLabel('昵称',{exact:true})).toHaveValue(original+'临时未保存');
  page.once('dialog',dialog=>dialog.accept());await page.getByRole('tab',{name:'我的收藏',exact:true}).click();await expect(page.getByRole('tab',{name:'我的收藏',exact:true})).toHaveAttribute('aria-selected','true');
  await page.getByRole('link',{name:'账号安全',exact:true}).click();await expect(page.getByRole('heading',{name:'账号安全',exact:true})).toBeVisible();await expect(page.getByRole('button',{name:'修改密码 · 暂未开放',exact:true})).toBeDisabled();
  await page.getByRole('link',{name:'隐私设置',exact:true}).click();await expect(page.getByRole('heading',{name:'隐私设置',exact:true})).toBeVisible();await expect(page.getByRole('checkbox')).toHaveCount(0);
  await page.goto('/account/settings',{waitUntil:'domcontentloaded'});await expect(page).toHaveURL(/account\?section=profile$/);await expect(page.getByRole('heading',{name:'个人资料',exact:true})).toBeVisible();
  await page.goto('/account?section=following&page=2&q=不存在',{waitUntil:'domcontentloaded'});await expect(page).toHaveURL(new RegExp('/users/'+auth.user.id+'\\?section=following'));
  await expect(page.locator('.relationship-panel')).toHaveAttribute('aria-busy','false');await page.getByRole('link',{name:'返回个人中心',exact:true}).click();await expect(page.getByRole('tab',{name:'我的收藏',exact:true})).toHaveAttribute('aria-selected','true');
  await page.goto('/account?section=home',{waitUntil:'domcontentloaded'});await expect(page).toHaveURL(new RegExp('/users/'+auth.user.id+'$'));await expect(page.getByRole('link',{name:'编辑资料',exact:true})).toHaveAttribute('href','/account?section=profile');
  await page.getByRole('link',{name:'管理我的内容',exact:true}).click();await expect(page).toHaveURL(/section=publications/);await page.getByLabel('发表状态',{exact:true}).selectOption('DRAFT');await expect(page.locator('#library-panel')).toHaveAttribute('aria-busy','false');
  const publicProfile=await context.request.get('/api/v1/users/'+auth.user.id+'/profile',{headers});const publicValue=(await publicProfile.json()).data.profile;expect(publicValue.username).toBeUndefined();expect(publicValue.permissions).toBeUndefined();
  let adminRoleBoundaryChecked=false;
  const admin=JSON.parse(readFileSync('../runtime/manual-test-accounts.json','utf8').replace(/^\uFEFF/,'')).find((a:any)=>a.username==='demo_admin'||a.role==='ADMIN');
  if(admin){const adminContext=await browser.newContext({baseURL});try{const signed=await adminContext.request.post('/api/v1/auth/login',{data:{username:admin.username,password:admin.password}});expect(signed.ok()).toBe(true);const identity=(await signed.json()).data,adminHeaders={Authorization:'Bearer '+identity.accessToken};const own=(await(await adminContext.request.get('/api/v1/me/profile-summary',{headers:adminHeaders})).json()).data;const shared=(await(await adminContext.request.get('/api/v1/users/'+identity.user.id+'/profile',{headers:adminHeaders})).json()).data;expect(own.profile.roles).toContain('ADMIN');expect(shared.profile.roles).not.toContain('ADMIN');expect(shared.profile.roles).not.toContain('REVIEWER');adminRoleBoundaryChecked=true;}finally{await adminContext.close();}}
  const feed=await context.request.get('/api/v1/posts',{headers,params:{pageSize:20}});expect(feed.ok()).toBe(true);const other=(await feed.json()).data.items.find((p:any)=>String(p.owner.id)!==String(auth.user.id));expect(other).toBeTruthy();
  for(const kind of ['bookmarks','history','likes'])expect((await context.request.get('/api/v1/users/'+other.owner.id+'/'+kind,{headers})).status()).toBe(404);
  expect((await context.request.get('/api/v1/me/publications/'+other.id,{headers})).status()).toBe(404);
  const guest=await browser.newContext({baseURL});try{for(const path of ['/me','/me/bookmarks','/me/history','/me/publications','/me/role-applications'])expect((await guest.request.get('/api/v1'+path)).status()).toBe(401);const guestPage=await guest.newPage();for(const path of ['/account?section=profile','/personal-library','/learning']){await guestPage.goto(path);await expect(guestPage).toHaveURL(/\/login(?:\?|$)/);}}finally{await guest.close();}
  await page.goto('/account',{waitUntil:'domcontentloaded'});await expect(page.locator('#library-panel')).toHaveAttribute('aria-busy','false');
  const viewports=[];for(const width of [1440,1280,1024,768,390,320]){await page.setViewportSize({width,height:1000});await page.evaluate(()=>window.scrollTo(0,0));const sizes=await page.evaluate(()=>({width:innerWidth,scroll:document.documentElement.scrollWidth,client:document.documentElement.clientWidth}));expect(sizes.scroll).toBeLessThanOrEqual(sizes.client);viewports.push(sizes);if(width===1440||width===390)await page.screenshot({path:output+'/private-'+(width===1440?'desktop':'mobile')+'.png',fullPage:false});}
  await page.setViewportSize({width:390,height:1000});await page.getByRole('button',{name:'更多管理入口',exact:true}).click();await page.getByRole('link',{name:'我的圈子',exact:true}).click();await expect(page.getByRole('button',{name:'更多管理入口',exact:true})).toHaveAttribute('aria-expanded','false');
  const menu=page.getByRole('button',{name:'账户菜单',exact:true});await menu.click();await expect(page.locator('#account-menu-panel > a')).toHaveCount(4);await expect(page.locator('#account-menu-panel > button')).toHaveCount(1);
  await page.screenshot({path:output+'/menu-mobile.png',fullPage:false});await page.locator('#account-menu-panel a[href="/personal-library"]').click();await expect(page.getByRole('heading',{name:'个人知识库',exact:true})).toBeVisible();await menu.click();await page.locator('#account-menu-panel a[href="/learning"]').click();await expect(page.getByRole('heading',{name:'学习与测验',exact:true})).toBeVisible();
  await menu.click();await page.locator('#account-menu-panel a').first().click();await expect(page).toHaveURL(new RegExp('/users/'+auth.user.id+'$'));await page.getByRole('link',{name:'编辑资料',exact:true}).click();await expect(page).toHaveURL(/section=profile$/);
  await page.goto('/account',{waitUntil:'domcontentloaded'});await page.setViewportSize({width:1440,height:1000});expect(errors).toEqual([]);
  writeFileSync(output+'/browser-summary.json',JSON.stringify({viewports,pageErrors:errors,adminRoleBoundaryChecked,privateAnonymousRejections:5,anonymousPageRedirects:3,otherUserPrivateRoutesRejected:4,checks:['private default','no duplicated public display','all private columns','unsaved profile query guard','legacy redirects','public/private pointers','5-item avatar menu','independent placeholders'],mutations:'none; unsaved edit discarded'},null,2));
 }finally{await context.close();}
});

test('compact account navigation and empty bookmarks fit desktop and mobile',async({page,baseURL})=>{
  const origin=new URL(baseURL!).origin
  expect(['127.0.0.1','localhost']).toContain(new URL(origin).hostname)
  const accounts=JSON.parse(readFileSync('../runtime/manual-test-accounts.json','utf8').replace(/^\uFEFF/,''))
  const {username,password}=accounts.find((a:{role:string})=>a.role==='LEARNER')
  const login=await page.request.post('/api/v1/auth/login',{data:{username,password}})
  expect(login.ok()).toBe(true)
  try {
    await page.route('**/api/v1/me/bookmarks**',route=>route.fulfill({
      json:{code:'OK',data:{items:[],total:0,page:1,pageSize:20}}
    }))
    await page.goto('/account')
    await expect(page.getByRole('link',{name:'去知识中心看看'})).toHaveAttribute('href','/knowledge')
    for (const width of [1440, 1280, 1024, 768, 390, 320]) {
      await page.setViewportSize({width, height:width===1440 ? 900 : 768});
      const layout=await page.locator('.account-center-page').evaluate(root=>{
        const nav=root.querySelector('.account-center-nav')!.getBoundingClientRect();
        const content=root.querySelector('.account-library')!.getBoundingClientRect();
        const tabs=root.querySelector('.account-center-tabs')!;
        return {navHeight:nav.height,bodyHeight:content.height,overflow:tabs.scrollWidth-tabs.clientWidth};
      });
      expect(await page.evaluate(()=>document.documentElement.scrollWidth)).toBeLessThanOrEqual(width+1);
      expect(layout.overflow).toBeLessThanOrEqual(1);
      if(width>=768){
        expect(layout.navHeight).toBeLessThan(680);
        expect(layout.bodyHeight).toBeGreaterThanOrEqual(layout.navHeight-1);
      }
    }
    const more=page.getByRole('button',{name:'更多管理入口'})
    await more.click()
    await page.getByRole('link',{name:'隐私设置',exact:true}).click()
    await expect(page.getByRole('heading',{name:'隐私设置'})).toBeVisible()
    await expect(more).toHaveAttribute('aria-expanded','false')
  } finally {
    await page.request.post('/api/v1/auth/logout',{headers:{Origin:origin,'X-CSRF-Token':'1'}})
  }
})
