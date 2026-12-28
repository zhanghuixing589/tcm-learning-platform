// Only launched by HomeLearningBrowserTest in a disposable QA database.
const {chromium,expect}=require('@playwright/test')
const {resolve}=require('node:path')
const assert=require('node:assert/strict')
const [port,prefix,resource,match,popular]=process.argv.slice(2)
const host='http://127.0.0.1:19457'
const output=resolve(__dirname,'../../runtime/learning-preview')
const trace=message=>console.log('HOME-LIVE '+message)
let step='setup'
;(async()=>{
  assert.match(process.env.TCM_QA_TEST_SCHEMA||'',/^qa_q0_[a-f0-9]{32}$/)
  assert.match(port,/^\d{4,5}$/)
  assert.equal(process.env.TCM_HOME_LEARNING_BROWSER,'1')
  process.chdir(resolve(__dirname,'..'))
  const {preview}=await import('vite')
  const api='http://127.0.0.1:'+port
  const server=await preview({configFile:false,preview:{port:19457,strictPort:true,host:'127.0.0.1',
    proxy:{'/api':api,'/ws/messages':{target:api,ws:true}}}})
  let browser
  try{
    browser=await chromium.launch({channel:'msedge',headless:true})
    async function login(suffix,mobile=false){
      const ctx=await browser.newContext({viewport:mobile?{width:390,height:844}:{width:1366,height:910}})
      const page=await ctx.newPage()
      page.setDefaultTimeout(18000)
      page.on('response',async r=>{
        if(!r.url().includes('/api/'))return
        if(r.status()>=400){
          const body=await r.json().catch(()=>({}))
          trace(r.status()+' '+new URL(r.url()).pathname+' '+body.code+' '+body.traceId)
        }
      })
      page.on('pageerror',e=>trace('page-error '+e.name))
      const result=await page.request.post(host+'/api/v1/auth/login',{data:{username:prefix+suffix,password:process.env.HOME_TEST_PASSWORD}})
      assert.equal(result.status(),200)
      return page
    }
    async function fit(page){
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth+1))
    }
    async function snap(page,locator,name){
      await fit(page)
      // Keep the sticky site header outside captures of tall, off-screen regions.
      await locator.screenshot({path:resolve(output,name+'.png'),animations:'disabled',style:'.site-header { visibility:hidden !important }'})
    }
    step='login'
    const author=await login('a'),reviewer=await login('b'),reader=await login('c',true),fresh=await login('e')
    for(const [kind,stem,keys,explanation] of [
      ['SINGLE','四时中，春之后是哪个季节？',['A'],'按春、夏、秋、冬的顺序，春之后是夏。'],
      ['MULTIPLE','下面哪些属于原文提及的四时？',['A','B'],'原文列出春、夏、秋、冬，夏和秋都属于四时。'],
      ['TRUE_FALSE','本文把春、夏、秋、冬合称为四时。',['A'],'“四时”在本文中指一年中的四个季节。']
    ]){
      step='submit-'+kind
      await author.goto(host+'/knowledge/'+resource)
      await author.getByText('为本条出题',{exact:true}).click()
      await author.locator('.rq-space select').selectOption(kind)
      await author.getByLabel('题干').fill(stem)
      if(kind!=='TRUE_FALSE'){
        if(kind==='MULTIPLE')await author.getByText('添加选项',{exact:true}).click()
        await author.getByLabel('选项 A',{exact:true}).fill('夏')
        await author.getByLabel('选项 B',{exact:true}).fill('秋')
        if(kind==='MULTIPLE')await author.getByLabel('选项 C',{exact:true}).fill('正午')
      }
      for(const key of keys)await author.getByLabel('正确答案 '+key,{exact:true}).check()
      await author.getByLabel('解析',{exact:true}).fill(explanation)
      await author.getByText('提交审核',{exact:true}).click()
      await author.getByText(/题目已独立提交/).waitFor()
      trace(step)
    }
    step='independent-review'
    await reviewer.goto(host+'/learning?tab=review')
    const queue=reviewer.locator('.rq-space article')
    await reviewer.locator('.rq-space h1').waitFor()
    const probeSizes=[]
    for(let i=0;i<5;i++){
      await reviewer.reload()
      await reviewer.locator('.rq-space h1').waitFor()
      await reviewer.waitForLoadState('networkidle')
      probeSizes.push(await queue.count())
    }
    trace('pending across reloads '+probeSizes.join(','))
    await expect(queue).toHaveCount(3,{timeout:10000})
    assert.deepEqual(probeSizes,[3,3,3,3,3])
    await snap(reviewer,queue.first(),'review')
    for(let left=3;left>0;left--){
      await queue.first().getByLabel('审核意见').fill('已核对原文、选项与解析。')
      await queue.first().getByRole('button',{name:'通过',exact:true}).click()
      await expect(queue).toHaveCount(left-1,{timeout:15000})
      if(left>1)await queue.first().getByLabel('审核意见').waitFor()
    }
    trace(step)
    step='mobile-start'
    await reader.goto(host+'/knowledge/'+resource)
    const firstAttempt=reader.waitForResponse(r=>r.url().endsWith('/learning/attempts')&&r.request().method()==='POST')
    await reader.getByText('自测 3 题').click()
    const data=(await (await firstAttempt).json()).data
    assert.equal(data.items.length,3)
    for(const q of data.items)assert.ok(!('correct' in q)&&!('explanation' in q))
    const form=reader.locator('.reading-quiz')
    await form.locator('fieldset').first().waitFor()
    for(const q of await form.locator('fieldset').all()){
      await q.locator('input').first().check()
    }
    await snap(reader,form,'questions')
    step='mobile-score'
    await form.getByText('提交并看解析').click()
    await form.getByText(/答对 2 \/ 3 题/).waitFor()
    await snap(reader,form,'answers')
    await form.getByRole('button',{name:'错题再练'}).click()
    await expect(form.locator('fieldset')).toHaveCount(1)
    for(const i of [0,1])await form.locator('input').nth(i).check()
    await form.getByText('提交并看解析').click()
    await form.getByText(/答对 1 \/ 1 题/).waitFor()
    await reader.goto(host+'/learning')
    await expect(reader.locator('.rq-space article')).toHaveCount(2,{timeout:15000})
    await snap(reader,reader.locator('.rq-space'),'history')
    trace('first=2/3 retry=1/1 history=2')
    step='cold-start'
    await fresh.goto(host)
    const first=page=>page.locator('.home-community-list article h3 a').first()
    await expect(first(fresh)).toHaveAttribute('href','/community/posts/'+popular,{timeout:15000})
    trace(step)
    step='personalized'
    await reader.setViewportSize({width:1366,height:950})
    await reader.goto(host)
    await expect(first(reader)).toHaveAttribute('href','/community/posts/'+match,{timeout:15000})
    await reader.locator('.discovery-community').scrollIntoViewIfNeeded()
    await snap(reader,reader.locator('.discovery-community'),'recommendations')
    await reader.locator('.feed-reason button').first().click()
    await reader.getByRole('button',{name:'撤销',exact:true}).waitFor()
    await expect(first(reader)).not.toHaveAttribute('href','/community/posts/'+match)
    await reader.getByRole('button',{name:'撤销',exact:true}).click()
    await expect(first(reader)).toHaveAttribute('href','/community/posts/'+match,{timeout:15000})
    await first(reader).click()
    await reader.waitForURL('**/community/posts/'+match)
    trace('personalized hide undo click PASS')
  }catch(error){
    trace('FAILED '+step+' '+error.name+' '+error.stack?.split('\n').find(s=>s.includes('home-learning-live.cjs')))
    for(const ctx of browser?.contexts()||[]){
      const page=ctx.pages()[0]
      if(page)await page.screenshot({path:resolve(output,'debug-'+browser.contexts().indexOf(ctx)+'.png')}).catch(()=>{})
    }
    process.exitCode=1
  }finally{
    if(browser)await browser.close()
    await server.close()
  }
})().catch(error=>{trace('FAILED '+step+' '+error.name+' '+error.stack?.split('\n').find(s=>s.includes('home-learning-live.cjs')));process.exitCode=1})
