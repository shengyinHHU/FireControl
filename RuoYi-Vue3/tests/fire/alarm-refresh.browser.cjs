const { withAlarmMaintenance } = require('./helpers/alarm-maintenance.cjs')
// Actual Vue; controlled backend/stream fixtures, not a live device deployment.
const {chromium}=require(process.env.PLAYWRIGHT_PATH||'playwright')
const {spawn}=require('node:child_process')
const fs=require('node:fs'),assert=require('node:assert/strict')
const base='http://127.0.0.1:5178'
const server=spawn(process.execPath,['node_modules/vite/bin/vite.js','--mode','firemock','--host','127.0.0.1','--port','5178','--strictPort'],{windowsHide:true,stdio:'ignore',env:{...process.env,VITE_FIRE_MAP_PROVIDER:'svg'}})
;(async()=>{let browser;let release;const slow=new Promise(r=>release=r),checks=[];try{
 for(let i=0;i<100;i++){try{if((await fetch(base)).ok)break}catch{}await new Promise(r=>setTimeout(r,100))}
 browser=await chromium.launch({executablePath:process.env.FIRE_BROWSER_EXECUTABLE||'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',headless:true})
 const context=await browser.newContext({viewport:{width:1440,height:1000},reducedMotion:'reduce'})
 await context.addCookies([{name:'Admin-Token',value:'fixture-only',url:base}])
 await context.addInitScript(()=>{
  const realFetch=window.fetch.bind(window)
  window.__streams=0;window.__streamAborts=0
  window.fetch=(url,options)=>{
   if(!String(url).endsWith('/fire/alarms/stream'))return realFetch(url,options)
   window.__streams++;window.__streamAuthorization=options.headers.Authorization
   const encoder=new TextEncoder()
   const stream=new ReadableStream({start(controller){window.__emitAlarm=()=>controller.enqueue(encoder.encode('event: alarm-change\ndata: refresh\n\n'));window.__endStream=()=>controller.close();options.signal.addEventListener('abort',()=>{window.__streamAborts++;try{controller.close()}catch{}})}})
   return Promise.resolve(new Response(stream,{headers:{'Content-Type':'text/event-stream'}}))
  }
 })
 let stage=0,alarmCalls=0,placeCalls=0,hostStatsCalls=0,fail=false,delay=0,active=0,maxActive=0,fixtureRows=null
 const event=n=>({id:'fire-'+n,sourceCode:'device',source:'消控室主机',kind:'fire',name:'实时火警测试'+n,placeName:'测试场所',placeId:'102',occurredAt:'2026-10-22 23:00:00',status:'待核验',lng:118.75,lat:32.22})
 withAlarmMaintenance(context)
    await context.route('**/dev-api/**',async route=>{
  const u=new URL(route.request().url()),p=u.pathname.replace('/dev-api','');let body={code:200,data:[],rows:[],total:0}
  if(p==='/getInfo')body={code:200,user:{userId:1,userName:'admin',nickName:'管理员',avatar:''},roles:['admin'],permissions:['*:*:*']}
  else if(p==='/getRouters')body={code:200,data:[]}
  else if(p==='/fire/gateways/stats'){hostStatsCalls++;await slow;body={code:200,data:{hosts:1,gateways:1,online:1}}}
  else if(p==='/fire/alarms/stats')body={code:200,data:{eventTotal:stage,fireEvents:stage,faultEvents:0}}
  else if(p==='/fire/119/status')body={code:200,data:{enabled:true}}
  else if(p==='/fire/places/list'){placeCalls++;body={code:200,rows:[],total:0}}
  else if(p==='/fire/places/map')body={code:200,data:[],truncated:false}
  else if(p==='/fire/alarms/list'){
   alarmCalls++;active++;maxActive=Math.max(active,maxActive);const snapshot=stage
   if(delay)await new Promise(r=>setTimeout(r,delay));active--
   const rows=fixtureRows??Array.from({length:snapshot},(_,i)=>event(i+1))
   body=fail?{code:500,msg:'测试警情查询失败'}:{code:200,rows,total:rows.length}
  }
  await route.fulfill({json:body}).catch(()=>{})
 })
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message))
 await page.goto(base+'/fire/dashboard',{waitUntil:'domcontentloaded'})
 await page.waitForFunction(()=>window.__emitAlarm!==undefined)
 while(alarmCalls<1)await page.waitForTimeout(20)
 assert.equal(alarmCalls,1,'map must not make a second initial alarm request')
 assert.equal(await page.evaluate(()=>window.__streamAuthorization),'Bearer fixture-only')
 stage=1;await page.evaluate(()=>window.__emitAlarm())
 await page.locator('.alarm-list').getByText('实时火警测试1',{exact:true}).waitFor({timeout:1800}).catch(async()=>{await page.getByText('实时火警测试1',{exact:true}).first().waitFor({timeout:1800})})
 assert.equal(hostStatsCalls,1);assert.equal(placeCalls,1);checks.push('SSE updates alarms before slow resource requests finish; map makes no duplicate alarm query')
 release();await page.waitForTimeout(200)
 const beforePolling=alarmCalls;stage=2
 await page.getByText('实时火警测试2',{exact:true}).first().waitFor({timeout:4500})
 assert.ok(alarmCalls>beforePolling);assert.equal(placeCalls,1);assert.equal(hostStatsCalls,1);checks.push('3-second polling updates alarms without reloading static resources')
 delay=800;stage=3
 for(let i=0;i<12;i++)await page.evaluate(()=>window.__emitAlarm())
 await page.getByText('实时火警测试3',{exact:true}).first().waitFor({timeout:3000})
 assert.equal(maxActive,1);checks.push('notification bursts coalesce with no overlapping alarm requests')
 delay=0;fail=true;await page.evaluate(()=>window.__emitAlarm())
 await page.locator('.fire-error').filter({hasText:'测试警情查询失败'}).waitFor()
 assert.ok(await page.getByText('实时火警测试3',{exact:true}).count()>0)
 fail=false;stage=4
 await page.getByText('实时火警测试4',{exact:true}).first().waitFor({timeout:4500})
 checks.push('failed refresh retains prior alarms and automatically recovers through polling')
 const inside=Array.from({length:500},(_,i)=>{
  const n=500-i
  return {...event(n),id:'limit-'+n,name:'范围内警情'+n,occurredAt:new Date(Date.UTC(2026,10,24,0,n)).toISOString().slice(0,19).replace('T',' '),sourceCode:n%4===0?'device':'119',source:n%4===0?'传输装置':'119警情'}
 })
 // Newer out-of-area and non-displayable rows must not consume the 100 display slots.
 const outside=Array.from({length:150},(_,i)=>({...event(i),id:'outside-'+i,name:'范围外警情'+i,occurredAt:'2026-11-25 00:00:00',lng:118.777719,lat:32.265056}))
 const faults=Array.from({length:20},(_,i)=>({...event(i),id:'fault-'+i,name:'故障记录'+i,occurredAt:'2026-11-25 00:00:00',kind:'fault'}))
 fixtureRows=[...outside,...faults,...inside]
 await page.evaluate(()=>window.__emitAlarm())
 await page.locator('.alarm-card').filter({hasText:'范围内警情500'}).waitFor({timeout:4500})
 assert.equal(await page.locator('.alarm-card').count(),100)
 assert.match(await page.locator('.alarm-card').first().innerText(),/范围内警情500/)
 assert.match(await page.locator('.alarm-card').last().innerText(),/范围内警情401/)
 assert.equal(await page.locator('.alarm-limit-note').count(),1)
 assert.equal(await page.locator('.source-tabs button').filter({hasText:'全部'}).locator('b').innerText(),'100')
 assert.equal(await page.locator('.source-tabs button').filter({hasText:'119警情'}).locator('b').innerText(),'75')
 assert.equal(await page.locator('.fire-priority-note b').innerText(),'125','active-fire count must use the complete scoped snapshot')
 const mapRows=await page.evaluate(()=>{
  const map=document.querySelector('.fire-map').__vueParentComponent
  return map.props.alarmRows.map(row=>row.id)
 })
 assert.deepEqual(mapRows,inside.slice(0,100).map(row=>row.id),'map and list share the same latest 100 alarms')
 await page.getByRole('link',{name:'警情记录 ›'}).focus()
 assert.equal(await page.getByRole('link',{name:'警情记录 ›'}).evaluate(el=>el===document.activeElement),true)
 fs.mkdirSync('../outputs/dashboard-alarm-limit',{recursive:true})
 await page.screenshot({path:'../outputs/dashboard-alarm-limit/desktop.png'})
 await page.setViewportSize({width:390,height:844})
 await page.locator('.alarm-limit-note').scrollIntoViewIfNeeded()
 await page.screenshot({path:'../outputs/dashboard-alarm-limit/narrow.png'})
 assert.equal(await page.locator('.alarm-card').count(),100)
 checks.push('670 incoming rows become 100 geographically filtered/displayable cards and matching map rows; tab counts, full active-fire count, keyboard and narrow layout verified')
 await page.setViewportSize({width:1440,height:1000})
 const xuyao={id:'119:5620',sourceCode:'119',source:'119警情',caseTypeCode:'1',caseTypeName:'火警扑救',caseNatureName:'实警',name:'居民家冒烟',placeName:'江北新区徐窑小区2栋204室',occurredAt:'2026-12-10 15:52:01',status:'在场',workflowState:'intake',lng:118.73131816,lat:32.21127354}
 fixtureRows=[xuyao,...inside.slice(0,12)]
 await page.evaluate(()=>window.__emitAlarm())
 const xuyaoCard=page.locator('.alarm-card').filter({hasText:'江北新区徐窑小区2栋204室'})
 await xuyaoCard.waitFor({timeout:4500});assert.equal(await page.locator('.alarm-card').count(),13)
 await page.waitForFunction(()=>document.querySelector('.alarm-light-border')!==null)
 await page.getByRole('button',{name:'119警情：江北新区徐窑小区2栋204室 · 居民家冒烟',exact:true}).waitFor()
 const xuyaoMap=await page.evaluate(()=>{
  const map=document.querySelector('.fire-map').__vueParentComponent
  return {ids:map.props.alarmRows.map(row=>row.id),markers:document.querySelectorAll('.fire-alert-layer .fire-alert-marker').length}
 })
 assert.ok(xuyaoMap.ids.includes('119:5620'));assert.equal(xuyaoMap.markers,13,'MapPanel must retain every returned 119 marker, including Xuyao outside the old grid geometry')
 await page.waitForFunction(()=>!document.querySelector('.el-message'))
 fs.mkdirSync('../outputs/dashboard-119-scope',{recursive:true});await page.screenshot({path:'../outputs/dashboard-119-scope/desktop.png'})
 checks.push('reported 119:5620 Xuyao alarm appears in right-side list and MapPanel markers, and triggers the normal new-alarm signal without grid rechecking')
 fixtureRows=[{...xuyao,id:'119:no-position',name:'无坐标119警情',placeName:'无坐标警情样例',lng:null,lat:null}]
 await page.evaluate(()=>window.__emitAlarm())
 await page.locator('.alarm-card').filter({hasText:'无坐标警情样例'}).waitFor({timeout:4500})
 await page.waitForFunction(()=>document.querySelectorAll('.fire-alert-layer .fire-alert-marker').length===0)
 checks.push('returned 119 without coordinates stays in the list without generating an invalid map marker')
 fixtureRows=inside.slice(0,12)
 await page.evaluate(()=>window.__emitAlarm())
 await page.waitForFunction(()=>document.querySelectorAll('.alarm-card').length===12)
 assert.equal(await page.locator('.alarm-limit-note').count(),0)
 fixtureRows=[]
 await page.evaluate(()=>window.__emitAlarm())
 await page.locator('.alarm-list .fire-empty').waitFor()
 assert.equal(await page.locator('.alarm-card').count(),0)
 assert.equal(await page.locator('.alarm-limit-note').count(),0)
 checks.push('fewer than 100 and empty refreshes show every qualifying row and remove the limit hint')
 fixtureRows=null
 await page.evaluate(()=>window.__endStream());stage=5
 await page.getByText('实时火警测试5',{exact:true}).first().waitFor({timeout:4500})
 checks.push('polling continues after stream disconnect')
 await page.goto(base+'/fire/inspections',{waitUntil:'domcontentloaded'})
 const stoppedCalls=alarmCalls;await page.waitForTimeout(3500);assert.equal(alarmCalls,stoppedCalls)
 checks.push('leaving dashboard stops alarm polling and stream lifecycle')
 assert.deepEqual(errors,[])
 fs.mkdirSync('docs/verification',{recursive:true});fs.writeFileSync('docs/verification/alarm-refresh-browser.json',JSON.stringify({actualVue:true,fixtureHTTP:true,fixtureSSE:true,checks,alarmCalls,maxActive,errors},null,2))
 fs.writeFileSync('../outputs/dashboard-119-scope/browser.json',JSON.stringify({actualVue:true,fixtureHTTP:true,fixtureSSE:true,checks,alarmCalls,maxActive,errors},null,2))
 console.log(checks.join('\n'))
 }finally{release();await browser?.close();server.kill()}
})().catch(e=>{console.error(e);process.exitCode=1})
