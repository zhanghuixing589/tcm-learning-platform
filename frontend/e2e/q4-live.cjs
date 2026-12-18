// Invoked only by the opt-in, disposable Spring test.
const {chromium}=require("@playwright/test");
const {resolve}=require("node:path");
const {randomUUID}=require("node:crypto");
const assert=require("node:assert/strict");

(async()=>{
  assert.equal(process.env.TCM_Q4_BROWSER,"1");
  assert.match(process.env.TCM_QA_TEST_SCHEMA||"",/^qa_q0_[a-f0-9]{32}$/);
  assert.match(process.argv[2],/^\d{4,5}$/);
  process.chdir(resolve(__dirname,".."));
  const {preview}=await import("vite");
  const target="http://127.0.0.1:"+process.argv[2];
  const host="http://127.0.0.1:19448";
  const app=await preview({configFile:false,preview:{host:"127.0.0.1",port:19448,strictPort:true,proxy:{"/api":target}}});
  let browser,step="launch";
  try{
    browser=await chromium.launch({channel:"msedge",headless:true});
    const page=await browser.newPage();
    const username="q4_"+randomUUID().slice(0,8),password=randomUUID().slice(0,8)+"Aa7!";
    page.on("response",res=>{
      if(res.status()>=400)console.error("HTTP",res.status(),new URL(res.url()).pathname);
    });
    step="register";
    assert.equal((await page.request.post(host+"/api/v1/auth/register",{data:{username,password,nickname:"合成读者"}})).status(),201);
    step="login";
    assert.equal((await page.request.post(host+"/api/v1/auth/login",{data:{username,password}})).status(),200);
    step="open";
    await page.goto(host+"/qa");
    await page.getByLabel("输入问题").fill("固定名称对应的合成测试文本是什么？简短摘录并标注 [C1]");
    step="answer";
    await page.getByRole("button",{name:"发送 ↑"}).click();
    const source=page.locator(".qa-source a").first();
    await source.waitFor({timeout:60000});
    assert.match(await source.getAttribute("href"),/editionId=81006.*unitId=81007.*blockId=81008/);
    step="save";
    await page.getByText("保存回答",{exact:true}).click();
    await page.getByText("取消保存").waitFor();
    await page.getByText("评价回答").click();
    await page.getByLabel("回答评价").selectOption("HELPFUL");
    await page.getByText("提交评价").click();
    await page.getByText("评价已更新").waitFor();
    step="original";
    const popup=page.waitForEvent("popup");
    await source.click();
    const reader=await popup;
    await reader.locator("#block-81008 mark").first().waitFor({timeout:15000});
    await reader.close();
    step="refusal";
    await page.getByText("＋ 新对话").click();
    await page.getByLabel("输入问题").fill("无相关材料");
    await page.getByRole("button",{name:"发送 ↑"}).click();
    await page.getByText(/当前没有可核验的资料/).waitFor();
  }catch(e){
    console.error("Q4 browser failed at",step,e.name);
    process.exitCode=1;
  }finally{
    if(browser)await browser.close();
    await app.close();
  }
})().catch(e=>{console.error("Q4 fixture",e.name);process.exitCode=1});
