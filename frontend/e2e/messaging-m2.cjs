// Run only through DirectMessageBrowserTest and the disposable MySQL test launcher.
const { chromium } = require('@playwright/test')
const { randomUUID } = require('node:crypto')
const { resolve } = require('node:path')
const assert = require('node:assert/strict')

;(async()=>{
  assert.equal(process.env.TCM_M2_BROWSER,'1')
  assert.match(process.env.TCM_QA_TEST_SCHEMA || '', /^qa_q0_[a-f0-9]{32}$/)
  assert.match(process.argv[2],/^\d{4,5}$/)
  process.chdir(resolve(__dirname,'..'))
  const {preview}=await import('vite')
  const host='http://127.0.0.1:19449'
  const app=await preview({configFile:false,preview:{host:'127.0.0.1',port:19449,strictPort:true,
    proxy:{'/ws/messages':{target:'http://127.0.0.1:'+process.argv[2],ws:true},'/api':'http://127.0.0.1:'+process.argv[2]}}})
  let browser, step='launch'
  const failures=[], frames=[]
  const verifyChannel=require('./messaging-channel.cjs')
  try {
    console.log('M4',step)
    browser=await chromium.launch({channel:'msedge',headless:true,timeout:120000})
    async function person(width,height,nickname) {
      const context=await browser.newContext({viewport:{width,height}})
      const page=await context.newPage()
      await page.addInitScript(()=>{
        const Native=window.WebSocket
        window.WebSocket=class extends Native {
          constructor(...args) {
            super(...args)
            if(this.url.endsWith('/ws/messages')) window.currentChannel=this
          }
        }
      })
      page.setDefaultTimeout(60000)
      page.on('websocket',ws=>{
        assert(ws.url().endsWith('/ws/messages'))
        ws.on('framereceived',({payload})=>{
          if(payload==='READY' || payload==='PONG') return
          const event=JSON.parse(payload)
          if(Object.keys(event).sort().join(',')!=='eventId,type,userSeq') failures.push('unexpected hint fields')
          frames.push({page,type:event.type})
        })
      })
      page.on('pageerror',()=>failures.push('page error'))
      page.on('response',res=>{if(res.status()>=400)failures.push(res.status()+' '+new URL(res.url()).pathname.replace(/\d+/g,'#'))})
      const username='m2_'+randomUUID().slice(0,9).replace('-','x'), password=randomUUID().slice(0,8)+'Aa7!'
      assert.equal((await page.request.post(host+'/api/v1/auth/register',{data:{username,password,nickname}})).status(),201)
      const response=await page.request.post(host+'/api/v1/auth/login',{data:{username,password}})
      assert.equal(response.status(),200)
      const data=(await response.json()).data
      return {page,id:data.user.id,access:data.accessToken}
    }
    async function fit(page) {
      assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1))
      const box=await page.locator('.dm-shell').boundingBox()
      assert(box && box.width>250 && box.height>240)
    }
    const button=(page,name)=>page.getByRole('button',{name,exact:true})
    const click=async(page,name)=>button(page,name).click()
    step='accounts'
    console.log('M4',step)
    const {page:a,access}=await person(1366,860,'甲学友')
    const {page:b,id}=await person(390,844,'乙学友')
    step='profile to first request'
    console.log('M4',step)
    await a.goto(host+'/users/'+id)
    await a.locator('.public-message-button').click()
    await a.getByLabel('输入消息').fill('请教一个学习问题')
    await click(a,'发送请求')
    await a.getByText('暂时不能继续发送',{exact:false}).waitFor()
    await fit(a)
    step='mobile request inbox'
    console.log('M4',step)
    await b.goto(host+'/messages/chats')
    await b.locator('.dm-nav a[href="/messages/requests"]').click()
    await b.getByText('请教一个学习问题',{exact:true}).waitFor()
    await fit(b)
    await click(b,'回复')
    await b.getByLabel('回复请求').fill('欢迎讨论')
    await click(b,'接受并回复')
    await b.locator('.dm-stream').getByText('欢迎讨论').waitFor()
    await fit(b)
    step='live reply'
    console.log('M4',step)
    await a.locator('.dm-stream').getByText('欢迎讨论').waitFor()
    await a.getByLabel('输入消息').fill('一起读书')
    await a.getByLabel('输入消息').press('Enter')
    await a.locator('.dm-stream').getByText('一起读书').waitFor()
    step='live message'
    console.log('M4',step)
    await b.locator('.dm-stream').getByText('一起读书').waitFor()
    assert.equal(await b.locator('.dm-recent').isVisible(),false)
    step='M5 chat and detail shares'
    console.log('M5',step)
    await click(b,'＋ 分享')
    await b.getByLabel('分享类型').selectOption('USER')
    await b.getByLabel('搜索分享对象').fill('甲学友')
    await b.getByRole('dialog').getByRole('button',{name:'搜索',exact:true}).click()
    await b.getByRole('dialog').getByText('甲学友',{exact:true}).first().click()
    await b.getByLabel('分享附言').fill('查看名片')
    await click(b,'发送分享')
    await a.locator('.dm-stream').getByText('查看名片').waitFor()
    await fit(b)
    await a.locator('.dm-card').first().click()
    step='M5 profile share'
    console.log('M5',step)
    await click(a,'分享给好友')
    await a.getByRole('dialog').getByText('乙学友',{exact:true}).click()
    await click(a,'发送分享')
    await b.locator('.dm-card').nth(1).waitFor()
    await a.goBack()
    await a.getByLabel('输入消息').waitFor()
    step='reconnect and recover last message'
    console.log('M4',step)
    await a.evaluate(()=>window.currentChannel.close())
    await b.getByLabel('输入消息').fill('复习笔记')
    await b.getByLabel('输入消息').press('Enter')
    await a.locator('.dm-stream').getByText('复习笔记').waitFor()
    assert.equal(await a.locator('.dm-stream').getByText('复习笔记').count(),1)
    step='quote and recall'
    console.log('M4',step)
    await a.bringToFront()
    await a.locator('article').filter({hasText:'复习笔记'}).getByLabel('消息操作').click()
    await click(a,'引用')
    await a.getByLabel('输入消息').fill('摘录讨论')
    await a.getByLabel('输入消息').press('Enter')
    await b.locator('article .dm-quote').filter({hasText:'复习笔记'}).waitFor()
    await a.locator('article').filter({hasText:'摘录讨论'}).getByLabel('消息操作').click()
    await click(a,'撤回')
    await b.getByText('对方撤回了一条消息',{exact:false}).waitFor()
    await click(a,'重新编辑')
    await a.waitForFunction(()=>document.querySelector('.dm-compose textarea')?.value==='摘录讨论')
    await a.getByLabel('输入消息').fill('')
    step='private image'
    console.log('M4',step)
    const buffer=await a.locator('.dm-avatar').first().screenshot({type:'png'})
    await a.locator('.dm-compose input[type=file]').setInputFiles({name:'test.png',mimeType:'image/png',buffer})
    await click(a,'发送图片')
    await b.locator('.dm-photo img').waitFor()
    await b.locator('.dm-photo').click()
    await b.getByText('保存图片').waitFor()
    await click(b,'关闭')
    await fit(b)
    step='pin and search'
    console.log('M4',step)
    await click(a,'更多')
    await click(a,'置顶')
    await a.locator('.dm-recent small').filter({hasText:'置顶'}).first().waitFor()
    await click(a,'查找记录')
    await a.getByLabel('查找本会话').fill('一起读书')
    await click(a,'查找')
    await a.locator('.dm-hit').click()
    await a.locator('article.highlight').waitFor()
    await click(a,'返回最新消息 ↓')
    step='mobile settings'
    console.log('M4',step)
    await b.getByLabel('返回会话列表').click()
    await b.locator('.dm-nav a[href="/messages/settings"]').click()
    await b.locator('.dm-panel select').selectOption('NOBODY')
    await b.getByText('接收范围已保存').waitFor()
    await click(a,'刷新消息')
    await a.getByText('当前无法向该用户发送消息').waitFor()
    await a.locator('.dm-stream').getByText('一起读书').waitFor()
    step='personal unread across tabs'
    console.log('M4',step)
    assert(frames.some(f=>f.page===a && f.type==='DM_NEW'))
    assert(frames.some(f=>f.page===b && f.type==='DM_NEW'))
    await a.bringToFront()
    await a.locator('.portal-dm-count').waitFor({state:'hidden',timeout:8000})
    step='open second tab'
    console.log('M4',step)
    const other=await a.context().newPage()
    await other.goto(host+'/messages/chats')
    const reads=()=>frames.filter(f=>f.page===b && f.type==='SELF_READ_SYNC').length
    const previous=reads()
    step='manual unread'
    console.log('M4',step)
    await click(a,'标为未读')
    await other.locator('.dm-recent .dm-count.dot').waitFor({timeout:10000})
    step='clear manual unread'
    console.log('M4',step)
    await click(a,'取消标记')
    await other.locator('.dm-recent .dm-count.dot').waitFor({state:'hidden',timeout:10000})
    assert.equal(reads(),previous)
    await other.close()
    step='M6 mobile notification preview'
    console.log(step)
    const follow=await a.request.put(host+'/api/v1/users/'+id+'/follow',{headers:{Authorization:'Bearer '+access}})
    assert.equal(follow.status(),200)
    await b.bringToFront()
    await b.locator('.notice-bell > a').click()
    await b.locator('.notice-pop .preview-row .unread').first().waitFor()
    assert(await b.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1))
    await b.keyboard.press('Escape')
    await b.locator('.notice-pop').waitFor({state:'hidden'})
    assert(await b.locator('.notice-bell > a').evaluate(el=>el===document.activeElement))
    await b.goto(host+'/account/notifications?status=UNREAD&page=1')
    await b.locator('.notice-card.unread').filter({hasText:'新增关注'}).waitFor()
    await b.locator('.notice-card .follow-button').first().click()
    await b.locator('.notice-card .follow-button.is-following').first().waitFor()
    await click(b,'全部通知已读')
    await b.locator('.notice-empty').waitFor()
    step='M6 desktop notification filter'
    console.log(step)
    await a.bringToFront()
    await a.locator('.notice-bell > a').click()
    await a.locator('.notice-pop nav').getByText('互动',{exact:true}).click()
    await a.locator('.notice-pop .preview-row').filter({hasText:'新增关注'}).waitFor()
    await a.locator('.notice-pop header button').click()
    await a.locator('.notice-pop .preview-row span:not(.unread)').first().waitFor()
    await a.keyboard.press('Escape')
    step='blocking'
    console.log('M4',step)
    a.on('dialog',dialog=>dialog.accept())
    await click(a,'更多')
    await click(a,'拉黑')
    await a.locator('.dm-nav a[href="/messages/settings"]').click()
    await click(a,'解除拉黑')
    await a.getByText('黑名单为空').waitFor()
    step='one-time ticket and logout'
    console.log('M4',step)
    assert.equal(failures.length,0)
    await verifyChannel(a,host,access)
    step='M7 announcement'
    const [username,password]=require('node:fs').readFileSync(0,'utf8').split(' ')
    const mobile=await browser.newPage({viewport:{width:390,height:844}})
    const login=await mobile.request.post(host+'/api/v1/auth/login',{data:{username,password}})
    assert.equal(login.status(),200)
    await mobile.goto(host+'/messages/notifications/system')
    const urgent=mobile.getByRole('dialog').filter({hasText:'紧急维护演练'})
    await urgent.getByRole('button',{name:'关闭'}).click()
    await mobile.getByRole('button',{name:'平台公告'}).click()
    await mobile.locator('.notice-card').getByRole('button',{name:'我已知悉'}).click()
    await mobile.getByText('已确认知悉').waitFor()
    await mobile.reload()
    await mobile.getByText('已确认知悉').waitFor()
    assert.equal(await urgent.count(),0)
    assert(await mobile.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1))
    console.log('M7 mobile announcement and M4 desktop/mobile channel workflow passed')
  } catch(e) {
    console.error('M4 failed at',step,e.name,e.stack?.match(/messaging-[\w-]+\.cjs:\d+:\d+/)?.[0],failures)
    process.exitCode=1
  } finally {
    if (browser) await browser.close()
    app.httpServer.close()
  }
})()
