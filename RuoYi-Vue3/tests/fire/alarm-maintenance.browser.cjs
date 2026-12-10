// Two independent users' real Vue screens plus the operator UI. No business DB or live alarm audio.
const { chromium } = require(process.env.PLAYWRIGHT_PATH || 'playwright')
const { spawn } = require('node:child_process')
const fs = require('node:fs'), assert = require('node:assert/strict')
const base='http://127.0.0.1:5203',output='../outputs/alarm-maintenance'
const server=spawn(process.execPath,['node_modules/vite/bin/vite.js','--mode','production','--host','127.0.0.1','--port','5203','--strictPort'],{windowsHide:true,stdio:'ignore',env:{...process.env,VITE_FIRE_MAP_PROVIDER:'svg'}})
;(async()=>{
 let browser,pageA,pageB,admin,releaseOld
 const checks=[],errors=[];let revision=0,writes=0,controlFailure=false,dbFailure=false,deferA=false
 let control={revision:'initial',paused:false,changedAt:'2026-12-10T00:00:00Z',operator:'system'}
 const alarm=(id,name=id)=>({id,code:id,sourceCode:'119',source:'119警情',caseTypeCode:'1',name,placeName:'测试地点 '+name,occurredAt:'2026-12-01 10:00:00',lng:118.73131816,lat:32.21127354,workflowState:'intake',status:'在场'})
 let rows=[alarm('history','原有历史')],counts={a:0,b:0},held=false
 try {
  for(let i=0;i<100;i++){try{if((await fetch(base)).ok)break}catch{}await new Promise(resolve=>setTimeout(resolve,100))}
  browser=await chromium.launch({executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',headless:true})
  const make=async id=>{
   const context=await browser.newContext({viewport:{width:1440,height:1000},reducedMotion:'reduce'})
   await context.addCookies([{name:'Admin-Token',value:id,url:base}])
   await context.addInitScript(()=>{
    window.__plays=0;window.__audios=[]
    window.Audio=class {constructor(){this.paused=true;this.muted=false;this.volume=1;this.currentTime=0;window.__audios.push(this)}play(){this.paused=false;window.__plays++;return Promise.resolve()}pause(){this.paused=true}load(){}removeAttribute(){}}
    const nativeFetch=window.fetch.bind(window)
    window.fetch=(url,options)=>{
     if(!new URL(url,location.origin).pathname.endsWith('/stream'))return nativeFetch(url,options)
     return Promise.resolve(new Response(new ReadableStream({start(controller){if(String(url).includes('/alarms/stream'))window.__emit=()=>controller.enqueue(new TextEncoder().encode('event: alarm-change\ndata: refresh\n\n'));options.signal.addEventListener('abort',()=>{try{controller.close()}catch{}})}}),{headers:{'Content-Type':'text/event-stream'}}))
    }
   })
   await context.route('**/prod-api/**',async route=>{
    const req=route.request(),path=new URL(req.url()).pathname.replace('/prod-api','');let body={code:200,data:[],rows:[],total:0}
    if(path==='/getInfo')body={code:200,user:{userId:id==='admin'?1:id==='a'?22:23,userName:id,nickName:'测试用户'+id},roles:[id==='admin'?'admin':'viewer'],permissions:id==='admin'?['*:*:*']:['fire:dashboard:list','fire:alarms:list','fire:places:list']}
    else if(path==='/fire/alarms/maintenance') {
     if(req.method()==='GET')body=controlFailure?{code:500,msg:'维护状态测试不可用'}:{code:200,data:{...control}}
     else {
      writes++;const input=req.postDataJSON();assert.deepEqual(Object.keys(input).sort(),['paused','revision'])
      await new Promise(resolve=>setTimeout(resolve,250))
      if(input.revision!==control.revision)body={code:500,msg:'维护状态已被其他人修改，请重新加载'}
      else{control={revision:'revision-'+(++revision),paused:input.paused,changedAt:new Date().toISOString(),operator:'admin'};body={code:200,data:{...control}}}
     }
    } else if(path==='/fire/alarms/dashboard') {
     if(id==='a'||id==='b')counts[id]++
     const snapshot={control:{...control},available:!control.paused,rows:control.paused?[]:structuredClone(rows)}
     if(id==='a'&&deferA){deferA=false;held=true;snapshot.rows=[alarm('stale','不应采用的旧响应')];await new Promise(resolve=>releaseOld=resolve)}
     body=dbFailure&&!snapshot.control.paused?{code:500,msg:'数据库恢复中'}:{code:200,data:snapshot}
    } else if(path==='/fire/alarms/list')body={code:200,rows:rows.slice(0,20),total:rows.length}
    else if(path.endsWith('/stats'))body={code:200,data:{}}
    else if(path==='/fire/places/map')body={code:200,data:[],truncated:false}
    await route.fulfill({json:body}).catch(()=>{})
   })
   const page=await context.newPage();page.setDefaultTimeout(10000);page.on('pageerror',e=>errors.push(e.message));return page
  }
  pageA=await make('a');pageB=await make('b');admin=await make('admin')
  await Promise.all([pageA.goto(base+'/fire/dashboard'),pageB.goto(base+'/fire/dashboard'),admin.goto(base+'/fire/alarms')])
  for(const page of [pageA,pageB]){await page.locator('.alarm-card').filter({hasText:'原有历史'}).waitFor();assert.equal(await page.evaluate(()=>window.__plays),0)}
  const emit=async()=>{for(const page of [pageA,pageB])await page.evaluate(()=>window.__emit?.())}
  rows=[alarm('normal-new','维护前真实新增'),...rows];await emit()
  for(const page of [pageA,pageB]){await page.locator('.alarm-light-border').waitFor();await page.waitForFunction(()=>window.__plays===1)}
  deferA=true;await pageA.evaluate(()=>window.__emit());for(let i=0;i<100&&!held;i++)await new Promise(resolve=>setTimeout(resolve,20));assert.equal(held,true)
  await admin.getByRole('button',{name:'数据库维护',exact:true}).click()
  const dialog=admin.getByRole('dialog',{name:'数据库维护',exact:true})
  await dialog.getByText('正常运行 · 大屏新增警情提示已启用',{exact:true}).waitFor()
  await dialog.getByRole('button',{name:'开启维护模式',exact:true}).click()
  await admin.getByRole('dialog',{name:'开启数据库维护',exact:true}).getByRole('button',{name:'确认开启',exact:true}).click()
  await dialog.getByText('维护模式已开启 · 大屏报警提示暂停',{exact:true}).waitFor();await emit()
  for(const page of [pageA,pageB]){await page.getByRole('status').filter({hasText:'数据库维护中'}).waitFor();assert.equal(await page.locator('.alarm-light-border').count(),0);assert.equal(await page.evaluate(()=>window.__audios.every(audio=>audio.paused)),true)}
  checks.push('one operator pauses both independent users without closing screens, including a screen with an in-flight SQL snapshot; active audio/light stop')
  rows=[];dbFailure=true;const before={...counts};await new Promise(resolve=>setTimeout(resolve,3200));assert.deepEqual(counts,before)
  rows=Array.from({length:150},(_,i)=>alarm('restored-'+i,'恢复历史'+i));dbFailure=false
  await pageB.screenshot({path:(fs.mkdirSync(output,{recursive:true}),output+'/paused.png')})
  checks.push('maintenance control remains readable while SQL is unavailable; paused dashboards make no new snapshot queries')
  await dialog.getByRole('button',{name:'恢复正常提示',exact:true}).click()
  await admin.getByRole('dialog',{name:'恢复大屏报警提示',exact:true}).getByRole('button',{name:'确认恢复',exact:true}).click()
  await dialog.getByText('正常运行 · 大屏新增警情提示已启用',{exact:true}).waitFor();await emit()
  for(const page of [pageA,pageB])await page.getByRole('status').filter({hasText:'数据库维护中'}).waitFor({state:'hidden'})
  releaseOld();releaseOld=null
  for(const page of [pageA,pageB]){await page.waitForFunction(()=>document.querySelectorAll('.alarm-card').length===100);assert.equal(await page.locator('.alarm-light-border').count(),0);assert.equal(await page.evaluate(()=>window.__plays),1);assert.equal(await page.locator('.alarm-card').filter({hasText:'不应采用的旧响应'}).count(),0)}
  checks.push('restoring 150 records under new IDs is silent for both screens; a delayed old-generation response cannot create an alert')
  rows=[alarm('late-genuine','恢复后新收到的真实警情'),...rows];await emit()
  for(const page of [pageA,pageB]){await page.locator('.alarm-card').filter({hasText:'恢复后新收到的真实警情'}).waitFor();await page.waitForFunction(()=>window.__plays===2);await page.locator('.alarm-light-border').waitFor()}
  checks.push('newly received real incident after resume alerts on both screens even when its source alarm time is old')
  controlFailure=true;await emit()
  for(const page of [pageA,pageB]){await page.locator('.fire-error').filter({hasText:'提示已暂缓'}).waitFor();assert.equal(await page.locator('.alarm-light-border').count(),0)}
  controlFailure=false;await emit()
  for(const page of [pageA,pageB]){await page.waitForFunction(()=>!document.querySelector('.fire-error'));assert.equal(await page.evaluate(()=>window.__plays),2)}
  checks.push('control outage suspends signals and status recovery does not replay an existing batch')
  control={...control,revision:'other-operator'}
  await dialog.getByRole('button',{name:'开启维护模式',exact:true}).click();await admin.getByRole('dialog',{name:'开启数据库维护',exact:true}).getByRole('button',{name:'确认开启',exact:true}).click()
  await dialog.getByRole('alert').filter({hasText:'维护状态已被其他人修改'}).waitFor();assert.equal(control.paused,false)
  await dialog.getByRole('button',{name:'重新加载状态',exact:true}).click();await dialog.getByText('正常运行 · 大屏新增警情提示已启用',{exact:true}).waitFor()
  await admin.setViewportSize({width:390,height:844});await dialog.getByRole('button',{name:'开启维护模式',exact:true}).scrollIntoViewIfNeeded();await admin.screenshot({path:output+'/operator-mobile.png',fullPage:true})
  await pageA.goto(base+'/fire/alarms');await pageA.getByRole('heading',{name:'消防警情记录',exact:true}).waitFor();assert.equal(await pageA.getByRole('button',{name:'数据库维护',exact:true}).count(),0)
  checks.push('operator conflict has reload and narrow-screen controls; ordinary viewers cannot access the maintenance entry')
  assert.deepEqual(errors,[]);fs.writeFileSync(output+'/browser.json',JSON.stringify({actualVue:true,productionMode:true,independentUsers:2,operatorUI:true,fixtureHTTP:true,audioStateSpy:true,checks,errors,writes,businessDatabaseAccessed:false},null,2));console.log(checks.join('\n'))
 }catch(error){fs.mkdirSync(output,{recursive:true});await admin?.screenshot({path:output+'/failure.png',fullPage:true}).catch(()=>{});throw error}
 finally{releaseOld?.();await browser?.close();server.kill()}
})().catch(error=>{console.error(error);process.exitCode=1})
