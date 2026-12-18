import {test,expect} from "@playwright/test";

for (const width of [1366,390]) test("knowledge chat and formula "+width,async({page})=>{
  await page.setViewportSize({width,height:850});
  const errors:string[]=[];
  page.on("pageerror",e=>errors.push(e.message));
  const user={id:"1",username:"fixture",nickname:"学习者",roles:["LEARNER"],permissions:["qa:ask"]};
  const ranges=[{unitId:"81",blockId:"82",start:1,end:4}];
  const result={id:"5",status:"COMPLETED",body:"合成答复 [C1]",citations:[
    {key:"C1",canRead:true,documentId:"80",editionId:"85",locator:{ranges},quote:"合成原文",title:"测试文献"}],
    invalidKeys:["C2"],saved:false,rating:"",run:{id:"1",route:"STRUCTURED",hits:1,latencyMs:33}};
  let submitted=false;
  const herb={name:"甲",revisionId:"7",resourceId:"1"};
  const items=[{position:0,name:"甲",state:"UNIQUE",options:[herb]}];
  await page.route("**/api/v1/**",async route=>{
    const req=route.request(), path=new URL(req.url()).pathname.slice(7);
    let data:unknown={items:[],total:0};
    if(path==="/auth/refresh")data={user,accessToken:"synthetic",expiresIn:600};
    if(path==="/knowledge/1")data={canonicalName:"测试条目",revisionId:"7"};
    if(path==="/qa/sessions")data=req.method()==="POST"?{id:"3"}:submitted?[{id:"3",title:"场景问题"}]:[];
    if(path==="/qa/saved")data=result.saved?[{id:"5",question:"场景问题",sessionId:"3"}]:[];
    if(path==="/qa/sessions/3/messages"){
      if(req.method()==="POST"){
        expect(req.postDataJSON().revisionId).toBe("7");
        expect(req.headers()["idempotency-key"]).toBeTruthy();
        submitted=true;
        data={userMessageId:"4",assistantMessageId:"5",status:"GENERATING"};
      }else data=[{...result,role:"ASSISTANT"},{id:"4",role:"USER",body:"场景问题",status:"COMPLETED"}];
    }
    if(path.endsWith("/stream")){
      const body=["meta","delta","citation","done"].map((e,i)=>
        "id: "+(i+1)+"\nevent: "+e+"\ndata: "+JSON.stringify({eventId:String(i+1),
          data:[{messageId:"5",runId:"1"},{text:"临时"},result.citations[0],result][i]})+"\n\n").join("");
      return route.fulfill({contentType:"text/event-stream",body});
    }
    if(path.startsWith("/qa/messages/5")){
      if(path.endsWith("/saved"))result.saved=req.postDataJSON().saved;
      if(path.endsWith("/feedback"))result.rating=req.postDataJSON().rating;
      data=result;
    }
    if(path.endsWith("/parse"))data={items,fingerprint:"a".repeat(64)};
    if(path.endsWith("/match"))data={items,notice:"合成对比",candidates:[{...herb,score:1,matched:[
      {herb,evidence:{documentId:"80",readingEditionId:"85",locator:{ranges},quoteText:"合成原文"}}],missing:[],extra:[]}]};
    await route.fulfill({json:{code:"OK",data}});
  });
  await page.goto("/qa?resourceId=1&revisionId=7");
  await expect(page.getByText("围绕「测试条目」提问")).toBeVisible();
  await page.getByLabel("输入问题").fill("场景问题");
  await page.getByRole("button",{name:"发送 ↑"}).click();
  await expect(page.getByText("合成答复 [C1]")).toBeVisible();
  await expect(page.getByText(/引用已失效/)).toBeVisible();
  const href=await page.getByText(/查看原文/).getAttribute("href");
  expect(href).toContain("/sources/80/read?editionId=85&unitId=81&blockId=82&start=1&end=4");
  await page.getByText("保存回答",{exact:true}).click();
  await expect(page.getByText("取消保存")).toBeVisible();
  await page.getByText("评价回答",{exact:true}).click();
  await page.getByLabel("回答评价").selectOption("HELPFUL");
  await page.getByText("提交评价").click();
  await expect(page.getByText("评价已更新")).toBeVisible();
  await page.getByRole("button",{name:"已保存",exact:true}).click();
  await page.locator(".qa-list button").click();
  await expect(page.getByText("取消保存")).toBeVisible();
  await page.getByRole("button",{name:"方剂解读"}).click();
  await page.getByLabel("药材组成").fill("甲");
  await page.getByText("解析药材").click();
  await page.getByText("确认组成并匹配").click();
  await expect(page.getByText(/组成重合度 100%/)).toBeVisible();
  expect(await page.evaluate(()=>document.documentElement.scrollWidth)).toBeLessThanOrEqual(width+1);
  expect(errors).toEqual([]);
});
