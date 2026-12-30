const {chromium,expect:baseExpect}=require('@playwright/test')
const {resolve}=require('node:path')
const assert=require('node:assert/strict')
const expect=baseExpect.configure({timeout:20000})
const [port,prefix,epub]=process.argv.slice(2)
const host='http://127.0.0.1:19460'
const title='K5样本甲'
const button=(p,name)=>p.getByRole('button',{name,exact:true})
const stage=msg=>console.log(msg)

async function account(browser,suffix,width){
  const context=await browser.newContext({viewport:{width,height:900}})
  const p=await context.newPage()
  p.setDefaultTimeout(25000)
  const login=await p.request.post(host+'/api/v1/auth/login',{data:{username:prefix+suffix,password:process.env.K5_PASSWORD}})
  assert.equal(login.status(),200)
  p.on('response',res=>{
    if(res.status()>=400 && res.url().startsWith(host+'/api/v1/'))
      console.log('HTTP',suffix,res.status(),new URL(res.url()).pathname)
  })
  return p
}


async function realBooks(browser){
  const fs=require('node:fs')
  const dir=process.env.TCM_K5_REAL_DIR
  const names=['本草纲目','黄帝内经','脉经','伤寒论']
  const paths=fs.readdirSync(dir,{recursive:true,withFileTypes:true})
    .filter(file=>file.isFile() && file.name.endsWith('.epub'))
  assert.equal(paths.length,4)
  const files=names.map(name=>{
    const file=paths.find(entry=>entry.name===name+'.epub')
    assert.ok(file)
    return resolve(file.parentPath,file.name)
  })
  const author=await account(browser,'a',1366)
  const reviewer=await account(browser,'r',1366)
  const viewer=await browser.newContext()
  const auth=await viewer.request.post(host+'/api/v1/auth/login',{data:{username:prefix+'v',password:process.env.K5_PASSWORD}})
  assert.equal(auth.status(),200)
  const headers={Authorization:'Bearer '+(await auth.json()).data.accessToken}
  await author.goto(host+'/contribute/sources/books')
  await author.locator('input[type=file]').setInputFiles(files)
  const queue=author.getByRole('complementary',{name:'古籍队列'})
  const wizard=author.locator('.source-wizard:visible')
  await expect(queue.locator('li button')).toHaveCount(4,{timeout:90000})
  await expect(queue.getByRole('alert')).toHaveCount(0)
  stage('FOUR_UPLOADS_OK')
  const docs=[]
  for(const [i,name] of names.entries()){
    await expect(wizard.getByText(name+'.epub',{exact:true})).toBeVisible()
    await expect(button(wizard,'下一步：授权与确认')).toBeEnabled()
    await expect(wizard.getByLabel('来源类型')).toHaveValue('BOOK')
    await expect(wizard.getByLabel('来源类型')).toBeDisabled()
    const titleInput=wizard.getByLabel('书目标题')
    const suggested=await titleInput.inputValue()
    stage('BOOK '+(i+1)+' metadataTitleMatch='+suggested.includes(name))
    await titleInput.fill(name)
    await wizard.getByLabel('书目说明').fill('用户提供的电子版，仅用于本机隔离导入及审核流程验收。')
    await button(wizard,'下一步：授权与确认').click()
    await wizard.getByLabel('许可类型').selectOption('AUTHORIZED')
    await wizard.getByLabel('版权或授权依据').fill('用户提供本地 EPUB 并要求本次测试，不据此认定公开传播权。')
    await wizard.getByLabel('授权范围',{exact:true}).fill('仅本次隔离环境导入、解析及测试审核，不对外开放。')
    await expect(wizard.locator('input[type=checkbox]')).toHaveCount(4)
    await expect(wizard.locator('input:checked')).toHaveCount(0)
    const wait=author.waitForResponse(r=>r.url().endsWith('/source-documents/confirm') && r.request().method()==='POST')
    await button(wizard,'确认并解析').click()
    const response=await wait
    assert.equal(response.status(),200)
    const doc=(await response.json()).data
    assert.equal(doc.sourceType,'BOOK')
    docs.push(doc.id)
    stage('BOOK '+(i+1)+' confirmed')
  }
  assert.equal(new Set(docs).size,4)
  for(const [i,id] of docs.entries()){
    const path=host+'/api/v1/source-documents/'+id
    const overview=()=>author.waitForResponse(r=>r.url()===path && r.request().method()==='GET')
    const first=overview()
    await author.goto(host+'/sources/'+id)
    let doc=(await (await first).json()).data
    for(let n=0;!doc.readingEditionId && n<120;n++){
      assert.ok(!['DEAD','RETRY_WAIT'].includes(doc.processingJob?.status),'processing failed')
      doc=(await (await overview()).json()).data
    }
    assert.ok(doc.readingEditionId)
    stage('BOOK '+(i+1)+' outcome='+doc.processingSummary.overallOutcome+' warningCount='+doc.processingSummary.warnings.length)
    assert.equal(doc.processingSummary.overallOutcome,'SUCCEEDED')
    assert.equal(doc.processingSummary.warnings.length,0)
    const units=doc.processingSummary.units.length
    assert.ok(units>0)
    stage('BOOK '+(i+1)+' parsed units='+units+' warnings=0')
    assert.equal(doc.processingSummary.units[0].textReliable,false)
    const reader=await author.context().newPage()
    reader.on('response',r=>{if(r.status()>=400)stage('Reader HTTP '+r.status())})
    try{
      await reader.goto(host+'/sources/'+id+'/read')
      await expect.poll(()=>reader.locator('.reader-content img').first().evaluate(img=>img.naturalWidth,{timeout:15000})).toBeGreaterThan(0)
      stage('BOOK '+(i+1)+' first image rendered')
    }finally{await reader.close()}
    await button(author,'提交来源审核').click()
    await button(author,'撤回来源审核').waitFor()
    stage('BOOK '+(i+1)+' submitted')
    await reviewer.goto(host+'/reviews')
    await reviewer.locator('a[href^="/reviews/"]').filter({hasText:names[i]}).first().click()
    const scope=reviewer.getByRole('region',{name:'专业主题归类'})
    await scope.getByLabel('归类依据').fill('本地原件导入及审核验收，核对系统识别的专业领域。')
    if(!await scope.locator('input:checked').count()) await scope.getByLabel('古籍验收领域').check()
    await button(reviewer,'确认并领取').click()
    await reviewer.locator('#review-note').fill('隔离流程验收，核对原件、解析覆盖和授权开关。仅阅读参考，不作专业内容背书。')
    stage('BOOK '+(i+1)+' claimed')
    for(const field of await reviewer.locator('fieldset').filter({hasText:'逐主题专业意见'}).locator('textarea').all())
      await field.fill('本次仅核验导入流程及解析状态，不授权专业引用。')
    await expect(reviewer.getByLabel('批准用途',{exact:false}).filter({visible:true}).first()).toHaveValue('REFERENCE_ONLY')
    await button(reviewer,'确认审核结论').click()
    await reviewer.getByText('此任务已完成',{exact:false}).waitFor()
    stage('BOOK '+(i+1)+' decision recorded')
    const refreshed=overview()
    await author.reload()
    const approved=(await (await refreshed).json()).data
    assert.equal(approved.reviewState,'APPROVED')
    assert.equal(approved.approvedUse,'REFERENCE_ONLY')
    for(const suffix of ['/reader','/file']){
      const result=await viewer.request.get(path+suffix,{headers})
      assert.ok([403,404].includes(result.status()),suffix+' unexpected '+result.status())
      await result.dispose()
    }
    stage('BOOK '+(i+1)+' approved reference-only; learner reading/download denied')
  }
}
async function exercise(browser){
  const author=await account(browser,'a',1366)
  const reviewer=await account(browser,'r',1366)
  await author.goto(host+'/contribute')
  await author.getByRole('link',{name:'古籍导入',exact:true}).click()
  const file={name:'second.txt',mimeType:'text/plain',buffer:Buffer.from('卷一 合成文字样本乙')}
  const book={name:'fixture.epub',mimeType:'application/epub+zip',buffer:require('node:fs').readFileSync(epub)}
  await author.locator('input[type=file]').setInputFiles([book,file,{...book,name:'again.epub'},
    {...file,name:'unsupported.csv'}])
  const queue=author.getByRole('complementary',{name:'古籍队列'})
  await expect(queue.getByText(/原件相同/)).toBeVisible()
  await expect(queue.getByText(/请选择非空/)).toBeVisible()
  const wizard=author.locator('.source-wizard:visible')
  await expect(wizard.getByLabel('书目标题')).toHaveValue(title)
  await expect(wizard.getByLabel('来源类型')).toHaveValue('BOOK')
  await expect(wizard.getByLabel('来源类型')).toBeDisabled()
  await wizard.getByLabel('书目说明').fill('合成校注版')
  await button(wizard,'仅保存书目草稿').click()
  await wizard.getByText('书目草稿已保存，尚未启动解析').waitFor()
  stage('Batch selection, duplicate detection, metadata and draft passed')
  await button(wizard,'下一步：授权与确认').click()
  await wizard.getByLabel('许可类型').selectOption('AUTHORIZED')
  await wizard.getByLabel('版权或授权依据').fill('合成版本授权甲')
  await wizard.getByLabel('授权范围',{exact:true}).fill('阅读与引文展示')
  await wizard.getByLabel('公开阅读全文').check()
  await wizard.getByLabel('展示引文').check()
  await button(wizard,'确认并解析').click()
  await expect(queue.getByRole('link',{name:/核对解析/})).toHaveCount(1)
  await author.setViewportSize({width:390,height:844})
  await expect(wizard.getByText('second.txt')).toBeVisible()
  await expect.poll(()=>author.evaluate(()=>document.documentElement.scrollWidth)).toBeLessThanOrEqual(390)
  await expect(button(wizard,'下一步：授权与确认')).toBeEnabled()
  await wizard.getByLabel('书目标题').fill('K5样本乙')
  await button(wizard,'下一步：授权与确认').click()
  await expect(wizard.getByLabel('版权或授权依据')).toHaveValue('')
  await expect(wizard.getByLabel('公开阅读全文')).not.toBeChecked()
  await wizard.getByLabel('许可类型').selectOption('AUTHORIZED')
  await wizard.getByLabel('版权或授权依据').fill('合成版本授权乙')
  await wizard.getByLabel('授权范围',{exact:true}).fill('仅供核对')
  await button(wizard,'确认并解析').click()
  await expect(queue.getByRole('link',{name:/核对解析/})).toHaveCount(2)
  await author.setViewportSize({width:1366,height:900})
  stage('Desktop and mobile confirmations with independent rights passed')
  const dest=await queue.getByRole('link',{name:/核对解析/}).first().getAttribute('href')
  await author.goto(host+dest)
  await button(author,'提交来源审核').waitFor({timeout:75000})
  await expect(author.getByText('关联创建科普书稿')).toHaveCount(0)
  await expect(author.getByText('资料处理结果',{exact:true})).toBeVisible()
  await button(author,'提交来源审核').click()
  await button(author,'撤回来源审核').waitFor()
  stage('Parsed and submitted for source review')
  await reviewer.goto(host+'/reviews')
  await reviewer.locator('a[href^="/reviews/"]').filter({hasText:title}).first().click()
  await expect(reviewer.getByLabel('古籍验收领域')).toBeChecked()
  await reviewer.getByLabel('归类依据').fill('合成书目主题')
  await button(reviewer,'确认并领取').click()
  await reviewer.locator('#review-note').fill('合成古籍书目与处理结果核对通过')
  const warnings=reviewer.locator('fieldset').filter({hasText:'来源处理覆盖与批准用途'}).first()
  for(const box of await warnings.locator('input[type=checkbox]').all())await box.check()
  await button(reviewer,'确认审核结论').click()
  await reviewer.getByText('此任务已完成',{exact:false}).waitFor()
  stage('Professional approval passed')
  await author.reload()
  await author.getByRole('link',{name:'关联创建科普书稿'}).click()
  await expect(author.getByLabel('资源标题')).toHaveValue(title)
  await expect(author.locator('input[type=file]')).toHaveCount(0)
  await expect(author.getByLabel('允许审核发布后公开阅读')).not.toBeChecked()
  await expect(author.getByLabel('版权来源')).toHaveValue('')
  await author.getByLabel('版权类型').selectOption('AUTHORIZED')
  await author.getByLabel('版权来源').fill('科普版本独立授权')
  await author.getByLabel('用途授权依据').fill('允许站内科普阅读')
  await author.getByLabel('允许审核发布后公开阅读').check()
  await button(author,'保存科普书稿并处理文件').click()
  await expect(author.getByRole('link',{name:'查看来源书目'})).toHaveAttribute('href',dest)
  await author.getByText(/科普书稿已保存并开始处理/).waitFor()
  stage('Independent BOOK draft created without uploading again')
}
async function run(){
  assert.match(process.env.TCM_QA_TEST_SCHEMA||'',/^qa_q0_[a-f0-9]{32}$/)
  assert.match(port,/^\d{4,5}$/)
  assert.equal(process.env.TCM_BOOK_BROWSER,'1')
  process.chdir(resolve(__dirname,'..'))
  const {preview}=await import('vite')
  const api='http://127.0.0.1:'+port
  const server=await preview({configFile:false,preview:{port:19460,strictPort:true,host:'127.0.0.1',
    proxy:{'/api':api,'/ws/messages':{target:api,ws:true}}}})
  let browser
  try{
    browser=await chromium.launch({channel:'msedge',headless:true})
    if(process.env.TCM_K5_REAL_DIR) await realBooks(browser)
    else await exercise(browser)
  }finally{
    await browser?.close()
    await server.close()
  }
}
run().catch(e=>{
  console.error(e.name,process.env.TCM_K5_REAL_DIR?'private book check failed':e.message.split('\n')[0],e.stack?.split('\n').filter(s=>s.includes('book-import-live.cjs')).join('\n'))
  process.exitCode=1
})
