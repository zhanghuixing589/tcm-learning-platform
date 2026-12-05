import { test, expect, type BrowserContext } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { mkdirSync, writeFileSync } from 'node:fs';

test('P6 restores only a reviewed synthetic role mapping through the API and preserves old-session revocation',async({browser,baseURL})=>{
  const manager=await browser.newContext({baseURL}),target=await browser.newContext({baseURL});
  const prefix=`rp_${Date.now()}`,password='P6Roles891!';
  try {
    const register=async(ctx:BrowserContext,suffix:string)=>{
      const username=`${prefix}_${suffix}`;
      const r=await ctx.request.post('/api/v1/auth/register',{data:{username,password,nickname:'P6合成回退演练'}});
      expect(r.status()).toBe(201);return {id:String((await r.json()).data.id),username};
    };
    const actor=await register(manager,'manager'),subject=await register(target,'target');
    execFileSync('python',['e2e/seed-role-permission.py',actor.id,subject.id,prefix],{windowsHide:true,stdio:'pipe'});
    const login=async(ctx:BrowserContext,username:string)=>{
      const r=await ctx.request.post('/api/v1/auth/login',{data:{username,password}});
      expect(r.status()).toBe(200);return (await r.json()).data.accessToken as string;
    };
    const admin={Authorization:`Bearer ${await login(manager,actor.username)}`};
    const mapping={userId:subject.id,roles:['ADMIN']};
    const assign=async(roles:string[])=>expect((await manager.request.put(`/api/v1/admin/users/${mapping.userId}/roles`,{headers:admin,data:{roles}})).status()).toBe(200);
    await assign(mapping.roles);
    const old={Authorization:`Bearer ${await login(target,subject.username)}`};
    const management=async(headers:Record<string,string>)=>(await target.request.get('/api/v1/admin/users',{headers})).status();
    expect(await management(old)).toBe(200);
    await assign(['LEARNER']);expect(await management(old)).toBe(403);
    const refresh=await target.request.post('/api/v1/auth/refresh',{headers:{'X-CSRF-Token':'1',Origin:new URL(baseURL!).origin}});expect(refresh.status()).toBe(200);
    const renewed={Authorization:`Bearer ${(await refresh.json()).data.accessToken}`};
    expect(await management(renewed)).toBe(403);
    await assign(mapping.roles);expect(await management(renewed)).toBe(200);
    const profile=await target.request.get('/api/v1/me',{headers:renewed});
    expect((await profile.json()).data.roles.sort()).toEqual(['ADMIN','LEARNER']);
    await login(target,subject.username);
    const folder=process.env.E2E_EVIDENCE_ROOT||'../runtime/role-permission-p6/browser-evidence';mkdirSync(folder,{recursive:true});
    writeFileSync(`${folder}/synthetic-role-restore.json`,JSON.stringify({managerId:actor.id,mapping,revocationAndRefreshVerified:true,restoredThroughRoleApi:true,passwordPreserved:true,permissionTableRollback:false},null,2));
  } finally {await Promise.allSettled([manager.close(),target.close()]);}
});
