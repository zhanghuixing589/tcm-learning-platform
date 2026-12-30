const {chromium,expect:baseExpect}=require('@playwright/test')
const {resolve}=require('node:path')
const assert=require('node:assert/strict')
const {once}=require('node:events')
const expect=baseExpect.configure({timeout:20000})
const [port,prefix]=process.argv.slice(2)
const host='http://127.0.0.1:19459'
const title='K4样本甲'
const gallery=p=>p.getByRole('region',{name:'药材图片'})
const button=(p,name)=>p.getByRole('button',{name,exact:true})
const stage=msg=>console.log(msg)
const headers=new WeakMap()

async function account(browser,suffix,width){
  const p=await browser.newPage({viewport:{width,height:900}})
  p.setDefaultTimeout(25000)
  const login=await p.request.post(host+'/api/v1/auth/login',{data:{username:prefix+suffix,password:process.env.K4_PASSWORD}})
  assert.equal(login.status(),200)
  headers.set(p,{Authorization:'Bearer '+(await login.json()).data.accessToken})
  p.on('request',req=>{
    if(req.url().startsWith(host+'/api/v1/') && req.headers().authorization)
      headers.set(p,{Authorization:req.headers().authorization})
  })
  p.on('response',res=>{
    if(res.status()>=400 && res.url().startsWith(host+'/api/v1/'))
      console.log('HTTP',suffix,res.status(),new URL(res.url()).pathname)
  })
  return p
}

async function photoStatus(p,url,expected){
  const res=await p.request.get(host+url,{headers:headers.get(p)})
  assert.equal(res.status(),expected)
  if(expected===200){
    assert.equal(res.headers()['content-type'],'image/jpeg')
    assert.match(res.headers()['cache-control'],/no-store/)
  }
  await res.dispose()
}

async function dimensions(images,widths){
  await expect.poll(()=>images.evaluateAll(list=>list.map(i=>i.naturalWidth))).toEqual(widths)
}
async function verify(p,widths,large){
  const g=gallery(p)
  await dimensions(g.locator('ol img'),widths)
  await expect(g.locator('ol img').first()).toBeVisible()
  if(large){
    await button(g,'放大第1张药材图片').click()
    await dimensions(g.locator('dialog img'),[large])
    await button(g,'关闭大图').click()
  }
}
async function post(p,path,action){
  const response=p.waitForResponse(r=>r.request().method()==='POST' && new URL(r.url()).pathname===path)
  await action()
  const res=await response
  assert.ok(res.ok(),'POST '+path+' returned '+res.status())
  return (await res.json()).data
}
async function approve(p,widths){
  await p.goto(host+'/reviews')
  await p.locator('a[href^="/reviews/"]').filter({hasText:title}).first().click()
  stage('Review opened')
  await verify(p,widths,widths[0]===480?720:320)
  await expect(gallery(p).locator('input')).toHaveCount(0)
  await expect(p.getByLabel('图集验收领域')).toBeChecked()
  await p.getByLabel('归类依据').fill('K4样本图集属于验收领域')
  await button(p,'确认并领取').click()
  await p.locator('#review-note').waitFor()
  stage('Classification and claim passed')
  await p.locator('#review-note').fill('已核对合成依据、图片顺序及封面')
  await button(p,'确认审核结论').click()
  await p.getByText('此任务已完成',{exact:false}).waitFor()
  await expect(p.getByText('审核已通过',{exact:true})).toBeVisible()
}
async function covers(p,width){
  for(const [path,selector] of [['/knowledge?type=HERB','.library-record'],['/','.home-entry-art']]){
    await p.goto(host+path)
    const cover=p.locator(selector+' img[alt="'+title+'药材封面"]')
    await dimensions(cover,[width])
    await expect(cover).toBeVisible()
  }
}

async function exercise(browser){
  const author=await account(browser,'a',1366)
  const reviewer=await account(browser,'r',1366)
  const viewer=await account(browser,'v',390)
  stage('Three independent sessions')
  await author.goto(host+'/contribute/knowledge/new')
  await author.getByLabel('知识类型',{exact:true}).selectOption('HERB')
  await author.getByLabel('规范名称').fill(title)
  await author.getByLabel('知识标题').fill(title)
  const body=author.getByLabel('知识正文')
  await body.fill('K4样本初稿')
  await author.getByRole('textbox',{name:'搜索来源'}).fill('K4合成依据')
  await button(author,'查找来源').click()
  await author.getByRole('combobox',{name:'来源资料'}).selectOption({label:'K4合成依据'})
  await author.getByPlaceholder('如：第 12 页 / 第一章').fill('上卷')
  await author.getByPlaceholder('核对原文后填写').fill('K4样本引文')
  await button(author,'添加依据').click()
  const draft=await post(author,'/api/v1/knowledge',()=>button(author,'保存知识草稿').click())
  await author.waitForURL(host+'/contribute/knowledge/'+draft.id)
  const detail='/knowledge/'+draft.id
  const root='/api/v1'+detail
  const photos=root+'/versions/'+draft.revisionId+'/images'
  const g=gallery(author)
  await body.fill('K4样本正文')
  stage('Draft saved')
  const files=await author.evaluate(()=>[320,720].map((width,i)=>{
    const canvas=document.createElement('canvas')
    canvas.width=width
    canvas.height=240
    const ctx=canvas.getContext('2d')
    ctx.fillStyle=i?'#329466':'#764522'
    ctx.fillRect(0,0,width,240)
    const mimeType=i?'image/jpeg':'image/png'
    return {name:i?'green.jpg':'brown.png',mimeType,data:canvas.toDataURL(mimeType).split(',')[1]}
  }))
  const upload=await post(author,photos,()=>g.locator('input[type=file]').setInputFiles(
    files.map(({name,mimeType,data})=>({name,mimeType,buffer:Buffer.from(data,'base64')}))))
  await verify(author,[320,480])
  const sorted=await post(author,photos,()=>button(g,'设为封面').click())
  assert.deepEqual(sorted.imageIds,[...upload.imageIds].reverse())
  await verify(author,[480,320],720)
  await expect(body).toHaveValue('K4样本正文')
  await button(author,'保存知识草稿').click()
  await author.getByText('知识草稿已保存',{exact:true}).waitFor()
  await author.reload()
  await verify(author,[480,320])
  await expect(body).toHaveValue('K4样本正文')
  const cover=photos+'/'+sorted.imageIds[0]
  await photoStatus(viewer,cover,404)
  stage('Draft upload, reorder, persistence, privacy passed')
  await button(author,'提交知识审核').click()
  await author.getByText('知识已提交审核，当前版本已冻结').waitFor()
  await expect(g.locator('input')).toHaveCount(0)
  await photoStatus(viewer,cover+'?thumbnail=true',404)
  stage('Frozen and private')
  await approve(reviewer,[480,320])
  stage('First review approved')
  await viewer.goto(host+detail)
  await verify(viewer,[480,320],720)
  await covers(viewer,480)
  stage('Public gallery, catalog and home cover passed')
  await author.reload()
  const copy=await post(author,root+'/revise',()=>button(author,'创建知识新稿').click())
  assert.deepEqual(copy.imageIds,sorted.imageIds)
  const next=root+'/versions/'+copy.revisionId+'/images'
  await verify(author,[480,320])
  author.once('dialog',dialog=>dialog.accept())
  const removed=await post(author,next,()=>button(g,'移除').first().click())
  assert.deepEqual(removed.imageIds,[sorted.imageIds[1]])
  await verify(author,[320])
  const replacement=next+'/'+removed.imageIds[0]
  await photoStatus(viewer,replacement,404)
  await viewer.goto(host+detail)
  await verify(viewer,[480,320])
  await button(author,'提交知识审核').click()
  await author.getByText('知识已提交审核，当前版本已冻结').waitFor()
  await photoStatus(viewer,replacement,404)
  await photoStatus(viewer,cover,200)
  stage('Draft removal and old publication isolated')
  await approve(reviewer,[320])
  await viewer.reload()
  await verify(viewer,[320],320)
  await covers(viewer,320)
  await photoStatus(viewer,replacement,200)
  await photoStatus(viewer,cover,200)
  stage('Second publication and historical version passed')
  const signal=once(process.stdin,'data')
  stage('READY_FOR_SUSPENSION')
  await signal
  process.stdin.pause()
  for(const path of [cover,replacement]){
    await photoStatus(viewer,path,404)
    await photoStatus(viewer,path+'?thumbnail=true',404)
  }
  stage('SUSPENDED_IMAGES_DENIED')
}

async function run(){
  assert.match(process.env.TCM_QA_TEST_SCHEMA||'',/^qa_q0_[a-f0-9]{32}$/)
  assert.match(port,/^\d{4,5}$/)
  assert.equal(process.env.TCM_HERB_BROWSER,'1')
  process.chdir(resolve(__dirname,'..'))
  const {preview}=await import('vite')
  const api='http://127.0.0.1:'+port
  const server=await preview({configFile:false,preview:{port:19459,strictPort:true,host:'127.0.0.1',
    proxy:{'/api':api,'/ws/messages':{target:api,ws:true}}}})
  let browser
  try{
    browser=await chromium.launch({channel:'msedge',headless:true})
    await exercise(browser)
  }finally{
    await browser?.close()
    await server.close()
  }
}
run().catch(e=>{
  console.error(e.name,e.message.split('\n')[0],e.stack?.split('\n').filter(s=>s.includes('herb-images-live.cjs')).join('\n'))
  process.exitCode=1
})
