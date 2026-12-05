import { test, expect, type BrowserContext } from '@playwright/test';
import { execFileSync } from 'node:child_process';

test('P6 retired role is inert, existing token follows explicit target roles and refresh cannot restore revoked authority',async({browser,baseURL})=>{
  const manager=await browser.newContext({baseURL}),target=await browser.newContext({baseURL});
  const prefix=`rp_${Date.now()}`,password='P6Final891!';
  try {
    const register=async(ctx:BrowserContext,suffix:string)=>{
      const username=`${prefix}_${suffix}`;
      const r=await ctx.request.post('/api/v1/auth/register',{data:{username,password,nickname:'P6最终权限验收'}});
      expect(r.status()).toBe(201);return {id:String((await r.json()).data.id),username};
    };
    const a=await register(manager,'manager'),u=await register(target,'target');
    execFileSync('python',['e2e/seed-role-permission.py',a.id,u.id,prefix],{windowsHide:true,stdio:'pipe'});
    execFileSync('python',['e2e/seed-retired-reviewer.py',u.id,prefix],{windowsHide:true,stdio:'pipe'});
    const login=async(ctx:BrowserContext,username:string)=>{const r=await ctx.request.post('/api/v1/auth/login',{data:{username,password}});expect(r.status()).toBe(200);return {Authorization:`Bearer ${(await r.json()).data.accessToken}`};};
    const ah=await login(manager,a.username),old=await login(target,u.username);
    const me=async(headers:Record<string,string>)=>(await (await target.request.get('/api/v1/me',{headers})).json()).data;
    const before=await me(old);
    expect(before.roles).toContain('REVIEWER');
    for(const p of ['knowledge:review','source:review','learning:review','community:moderate','community:post:pin','contribution:submit','community:article:history'])expect(before.permissions).not.toContain(p);
    expect((await target.request.get('/api/v1/reviews',{headers:old})).status()).toBe(403);
    const roles=async(values:string[])=>expect((await manager.request.put(`/api/v1/admin/users/${u.id}/roles`,{headers:ah,data:{roles:values}})).status()).toBe(200);
    await roles(['LEARNER','REVIEWER','CONTENT_OPERATOR']);
    expect((await target.request.get('/api/v1/reviews',{headers:old})).status()).toBe(200);
    const mapped=await me(old);expect(mapped.permissions).toContain('community:article:history');
    expect(mapped.permissions).not.toContain('source:review');expect(mapped.permissions).not.toContain('knowledge:review');
    const page=await target.newPage();await page.goto('/reviews');await expect(page.getByRole('heading',{name:'内容审核',exact:true})).toBeVisible();
    await roles(['LEARNER','REVIEWER']);
    expect((await target.request.get('/api/v1/reviews',{headers:old})).status()).toBe(403);
    const r=await target.request.post('/api/v1/auth/refresh',{headers:{'X-CSRF-Token':'1',Origin:new URL(baseURL!).origin}});
    expect(r.status()).toBe(200);const fresh={Authorization:`Bearer ${(await r.json()).data.accessToken}`};
    expect((await target.request.get('/api/v1/reviews',{headers:fresh})).status()).toBe(403);
    expect((await me(fresh)).roles.sort()).toEqual(['LEARNER','REVIEWER']);
    await page.reload();await expect(page).not.toHaveURL(/\/reviews/);
    await login(target,u.username);
  }finally{await Promise.allSettled([manager.close(),target.close()]);}
});
