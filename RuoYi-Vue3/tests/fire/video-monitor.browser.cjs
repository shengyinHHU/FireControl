// Actual Vue UI with controlled HTTP fixtures; optional captured provider FLV decode via VIDEO_LIVE=1 (not a live network test).
const {chromium}=require(process.env.PLAYWRIGHT_PATH || 'playwright')
const {spawn}=require('node:child_process')
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict')
const base='http://127.0.0.1:5177'
const production=process.env.VIDEO_UI_MODE==='production',apiPrefix=production?'/prod-api':'/dev-api'
// Production verification serves npm run build:prod output, including real routing.
const server=spawn(process.execPath,['node_modules/vite/bin/vite.js',...(production?['preview']:['--mode','firemock']),'--host','127.0.0.1','--port','5177','--strictPort'],{windowsHide:true,stdio:'ignore'})
;(async()=>{let browser;const checks=[];try{
 for(let i=0;i<100;i++){try{if((await fetch(base)).ok)break}catch{}await new Promise(r=>setTimeout(r,100))}
 browser=await chromium.launch({executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true})
 const context=await browser.newContext({viewport:{width:1440,height:1000},reducedMotion:'reduce'})
 await context.addInitScript(() => {
  window.audioCheck={started:0,energy:0,state:'none'}
  const NativeAudio=window.AudioContext
  window.AudioContext=class extends NativeAudio {
   constructor(...args){super(...args);this.addEventListener('statechange',()=>{window.audioCheck.state=this.state})}
   createBufferSource(){const source=super.createBufferSource();const start=source.start.bind(source);source.start=(...args)=>{window.audioCheck.started++;if(source.buffer){const samples=source.buffer.getChannelData(0);for(const value of samples)window.audioCheck.energy+=Math.abs(value)}return start(...args)};return source}
  }
 })
 await context.addCookies([{name:'Admin-Token',value:'fixture-only',url:base}])
 let treeFail=false,slowDirectory=false,longNames=false,directoryOrdering=false;let permissions=['*:*:*'];let fail=false,empty=false,previewCalls=0,flvSuccess=false,mediaRequests=0,closedStreams=0
 const live=process.env.VIDEO_LIVE==='1'||process.env.VIDEO_FLV_RELAY==='1'
 const relay=process.env.VIDEO_FLV_RELAY==='1'
 const runtime=path.resolve('../tools/video/runtime')
 const page=await context.newPage();const errors=[];page.on('pageerror',e=>{errors.push(e.message);console.log(e.stack)});page.on('console',m=>{if(m.text().startsWith('Video playback diagnostic:'))console.log(m.text())});page.on('requestfailed',r=>{if(r.url().includes('ctyunxs.cn'))console.log('MEDIA NETWORK:',r.failure()?.errorText)});page.on('response',r=>{if(r.url().includes('ctyunxs.cn')&&r.status()>=400)console.log('MEDIA HTTP:',r.status(),new URL(r.url()).pathname)})
 await context.route(`**${apiPrefix}/**`,async route=>{
  const u=new URL(route.request().url()),p=u.pathname.replace(apiPrefix,'');let body={code:200,data:[]}
  if(p.startsWith('/fire/video/flv/')) {
   assert.equal(route.request().headers()['authorization'],'Bearer fixture-only')
   if(route.request().method()==='DELETE'){closedStreams++;if(relay){await fetch('http://127.0.0.1:5186'+p,{method:'DELETE',headers:{Authorization:'Bearer fixture-only'}})}await route.fulfill({json:{code:200}});return}
   if(relay){await route.continue({url:'http://127.0.0.1:5186'+p});return}
   mediaRequests++
   await route.fulfill({body:live?fs.readFileSync(path.join(runtime,'flv-sample.flv')):Buffer.from([70,76,86,1,1,0,0,0,9,0,0,0,0]),contentType:'video/x-flv'});return
  }
  if(p==='/getInfo')body={code:200,user:{userId:1,userName:'admin',nickName:'管理员',avatar:''},roles:['admin'],permissions}
  else if(p==='/getRouters')body={code:200,data:[]}
  else if(p==='/fire/video/regions'){
   const region=u.searchParams.get('regionId')
   const root=directoryOrdering?[{id:90,name:'厂区监控',hasChildren:0},{id:1,name:'消控室监控',hasChildren:1},{id:91,name:'办公区监控',hasChildren:0}]:[{id:1,name:'消控室监控',hasChildren:1}]
   const nested=directoryOrdering?[{id:2,name:'子目录测试',hasChildren:1},{id:3,name:' 消控室监控 ',hasChildren:0},{id:4,name:'其他子目录',hasChildren:0}]:[{id:2,name:'子目录测试',hasChildren:0}]
   const unprioritized=directoryOrdering&&region==='2'?[{id:20,name:'西侧监控',hasChildren:0},{id:21,name:'东侧监控',hasChildren:0}]:[]
   body=treeFail?{code:500,msg:'目录加载测试失败'}:{code:200,data:empty?[]:!region?root:region==='1'?nested:unprioritized}
  }
  else if(p==='/fire/video/devices' && u.searchParams.get('regionId')){if(slowDirectory&&u.searchParams.get('regionId')==='1')await new Promise(r=>setTimeout(r,500));body={code:200,data:{lastId:-1,list:[{deviceCode:'region-'+u.searchParams.get('regionId'),deviceName:(longNames?'大厂街道消防值班室东侧出入口与综合服务中心走廊超长摄像头名称测试':'目录摄像头')+u.searchParams.get('regionId')}]}}}
  else if(p==='/fire/video/devices')body=fail?{code:500,msg:'监控接口测试失败'}:{code:200,data:{lastId:empty||u.searchParams.get('lastId')==='22'?-1:22,list:empty?[]:u.searchParams.get('lastId')==='22'?[{deviceCode:'fixture-3',deviceName:'摄像头三'}]:[{deviceCode:'fixture-1',deviceName:'测试摄像头一'},{deviceCode:'fixture-2',deviceName:'测试摄像头二'}]}}
  else if(p.endsWith('/preview')){if(relay){const response=await fetch('http://127.0.0.1:5186/preview',{headers:{Authorization:'Bearer fixture-only'}});await route.fulfill({json:await response.json()});return}previewCalls++;const protocol=u.searchParams.get('protocol');assert.ok(['flv','rtsp'].includes(protocol));body=protocol==='rtsp'?{code:200,data:{url:'rtsp://example.invalid/fixture-only'}}:(flvSuccess||live)?{code:200,data:{url:'/fire/video/flv/fixture-'+previewCalls,protocol:'flv',requiresAuth:true}}:{code:500,msg:'测试播放授权失败'}}
  else if(p.includes('/fire/'))body={code:200,data:[],rows:[],total:0}
  await route.fulfill({json:body})
 })
 await page.goto(base+'/fire/video',{waitUntil:'domcontentloaded'})
 const monitor=page.getByRole('region',{name:'真实视频监控'})
 await monitor.locator('.monitor-device').first().waitFor()
 assert.equal(previewCalls,0);checks.push('dedicated /fire/video uses real device listing and does not request streams automatically')
 if(!live){
  assert.equal(await monitor.getByRole('combobox',{name:'选择监控目录'}).count(),0)
  const tree=monitor.getByRole('tree',{name:'视频监控目录树'});await tree.getByText('消控室监控',{exact:true}).waitFor();assert.equal(await tree.getByText('子目录测试',{exact:true}).count(),0)
  treeFail=true;await tree.locator('.el-tree-node__content').filter({hasText:'消控室监控'}).locator('.el-tree-node__expand-icon').click();await monitor.getByRole('alert').filter({hasText:'目录加载测试失败'}).waitFor();treeFail=false;await monitor.getByRole('button',{name:'重试目录',exact:true}).click();await tree.getByText('消控室监控',{exact:true}).waitFor()
  await tree.locator('.el-tree-node__content').filter({hasText:'消控室监控'}).locator('.el-tree-node__expand-icon').click();await tree.getByText('子目录测试',{exact:true}).click();await monitor.getByText('目录摄像头2',{exact:true}).waitFor();assert.equal(await monitor.locator('.monitor-device').count(),1);assert.equal(previewCalls,0)
  const bounds=await monitor.locator('.monitor-tree-panel').boundingBox(),right=await monitor.locator('.monitor-content').boundingBox();assert.ok(bounds.x+bounds.width<=right.x);assert.equal(await monitor.locator('.monitor-tree-panel').evaluate(el=>getComputedStyle(el).backgroundColor),'rgb(11, 39, 66)');await page.locator('.el-message').filter({hasText:'目录加载测试失败'}).waitFor({state:'hidden'});await page.screenshot({path:'docs/verification/video-monitor-tree.png',fullPage:true})
  slowDirectory=true;await tree.getByText('消控室监控',{exact:true}).click();await monitor.getByRole('button',{name:'全部视频',exact:true}).click();await monitor.getByText('测试摄像头一',{exact:true}).waitFor();await page.waitForTimeout(650);assert.equal(await monitor.getByText('目录摄像头1',{exact:true}).count(),0);slowDirectory=false
  checks.push('left lazy directory tree expands real children, retries failures, filters right camera list, and ignores slow previous selection')
  await monitor.getByRole('button',{name:'加载更多',exact:true}).click()
  await monitor.getByText('摄像头三',{exact:true}).waitFor();checks.push('cursor pagination appends devices')
  await monitor.locator('.monitor-device').first().click()
  const dialog=page.getByRole('dialog');await dialog.locator('.fire-error').filter({hasText:'测试播放授权失败'}).waitFor()
  const downloaded=page.waitForEvent('download')
  await dialog.getByRole('button',{name:'下载 VLC 播放列表',exact:true}).click()
  assert.equal((await downloaded).suggestedFilename(),'camera-live.m3u')
  await page.keyboard.press('Escape');await dialog.waitFor({state:'hidden'});checks.push('preview failure shown; VLC fallback downloads; modal closes')
  flvSuccess=true
  await monitor.locator('.monitor-device').first().click()
  await page.waitForFunction(()=>!!document.querySelector('.live-stage video')?.src)
  for(let until=Date.now()+10000;mediaRequests<1&&Date.now()<until;)await page.waitForTimeout(100)
  assert.ok(mediaRequests>=1)
  // Controlled UI readiness only; actual provider sample decode is tested in VIDEO_LIVE mode.
  await dialog.locator('video').evaluate(v=>Object.defineProperty(v,'videoWidth',{configurable:true,get:()=>640}))
  await dialog.locator('video').dispatchEvent('playing')
  await dialog.getByRole('button',{name:'重新连接',exact:true}).click()
  for(let until=Date.now()+10000;(mediaRequests<2||closedStreams<1)&&Date.now()<until;)await page.waitForTimeout(100)
  assert.ok(mediaRequests>=2&&closedStreams>=1)
  await page.keyboard.press('Escape');await dialog.waitFor({state:'hidden'})
  await page.waitForTimeout(300)
  assert.equal(closedStreams,2)
  checks.push('FLV requests carry auth; reconnect and close destroy MSE and delete owned streams; no HLS/RTC fallback')
  fail=true;await monitor.getByRole('button',{name:'刷新设备',exact:true}).click()
  await monitor.getByRole('alert').waitFor();assert.equal(await monitor.locator('.monitor-device').count(),0)
  fail=false;empty=true;await monitor.getByRole('button',{name:'重试',exact:true}).click();await monitor.getByText('当前目录暂无摄像头',{exact:true}).waitFor()
  empty=false;await monitor.getByRole('button',{name:'刷新设备',exact:true}).click();await monitor.locator('.monitor-device').first().waitFor()
  checks.push('failure clears stale rows, retry and empty states work without demo fallback')
 }else{
  await monitor.locator('.monitor-device').first().click()
  try{await page.waitForFunction(()=>{let v=document.querySelector('.live-stage video');return v&&v.videoWidth>0&&v.readyState>=2},{},{timeout:45000});if(relay)await page.waitForFunction(()=>{const v=document.querySelector('.live-stage video');return v?.currentTime>5&&v.getVideoPlaybackQuality().totalVideoFrames>50},{},{timeout:20000});checks.push({result:relay?'LIVE FLV RELAY DECODED':'PROVIDER FLV SAMPLE DECODED',video:await page.locator('.live-stage video').evaluate(v=>({width:v.videoWidth,height:v.videoHeight,frames:v.getVideoPlaybackQuality().totalVideoFrames,currentTime:v.currentTime}))});if(process.env.VIDEO_G711==='1'){
    const cdp=await context.newCDPSession(page);await cdp.send('DOM.enable');await cdp.send('CSS.enable')
    const tree=await cdp.send('DOM.getDocument',{depth:-1,pierce:true});const nativeVolume=[]
    async function inspect(node){
      const attrs=node.attributes||[]
      if(attrs.some(value=>['-webkit-media-controls-mute-button','-webkit-media-controls-volume-slider','-webkit-media-controls-volume-control-container'].includes(value))){
        const {computedStyle}=await cdp.send('CSS.getComputedStyleForNode',{nodeId:node.nodeId});nativeVolume.push({control:attrs.find(value=>value.startsWith('-webkit-media-controls-')),display:computedStyle.find(row=>row.name==='display')?.value})
      }
      for(const child of [...(node.children||[]),...(node.shadowRoots||[])])await inspect(child)
    }
    await inspect(tree.root);assert.ok(nativeVolume.length>=2);assert.ok(nativeVolume.every(row=>row.display==='none'));checks.push({nativeVolumeHidden:nativeVolume});await cdp.detach()
    const sound=page.getByRole('button',{name:'开启声音',exact:true});await sound.click();await page.waitForFunction(()=>window.audioCheck.started>5&&window.audioCheck.energy>0,{},{timeout:10000});assert.equal(await page.locator('.live-stage video').evaluate(v=>v.muted),false);checks.push({g711Audio:await page.evaluate(()=>window.audioCheck)});await page.getByRole('button',{name:'关闭声音',exact:true}).click();assert.equal(await page.locator('.live-stage video').evaluate(v=>v.muted),true)
   }await page.screenshot({path:'docs/verification/video-flv'+(process.env.VIDEO_G711==='1'?'-g711':relay?'-live':'-sample')+'.png'})}catch{throw Error('FLV SAMPLE NOT DECODED: '+await page.getByRole('dialog').innerText())}
  await page.keyboard.press('Escape');await page.getByRole('dialog').waitFor({state:'hidden'});await page.waitForTimeout(300);assert.ok(closedStreams>=1);if(process.env.VIDEO_G711==='1'){await page.waitForFunction(()=>window.audioCheck.state==='closed');checks.push('G.711 AudioContext closes with dialog')}
 }
 await page.setViewportSize({width:720,height:900});await page.keyboard.press('Tab')
 fs.mkdirSync('docs/verification',{recursive:true});await page.screenshot({path:'docs/verification/video-monitor-narrow.png',fullPage:true})
 assert.equal(await page.getByText('恢复示例数据',{exact:true}).count(),0)
 if(production)await page.goto(base+'/fire/inspections',{waitUntil:'domcontentloaded'})
 else await page.getByRole('link',{name:'查岗管理',exact:true}).click()
 await page.getByRole('heading',{name:'查岗管理',exact:true}).waitFor()
 checks.push('keyboard/narrow viewport and separate inspection management route')
 if(!live){
  await page.setViewportSize({width:1440,height:1000})
  await page.goto(base+'/fire/dashboard',{waitUntil:'domcontentloaded'})
  const panel=page.locator('.inspections-panel')
  await panel.getByRole('tab',{name:'视频监控',exact:true}).click()
  await panel.locator('.monitor-device').first().waitFor();assert.equal(await panel.getByRole('link',{name:'全部监控 ›',exact:true}).getAttribute('href'),'/fire/video')
  const compactTree=panel.getByRole('tree',{name:'视频监控目录树'})
  await compactTree.getByText('消控室监控',{exact:true}).waitFor()
  assert.equal(await panel.getByRole('combobox').count(),0)
  assert.equal(await panel.getByText('fixture-1',{exact:true}).count(),0)
  assert.equal(await panel.getByText('状态未知',{exact:true}).count(),0)
  const beforeTreePreview=previewCalls
  await compactTree.getByText('消控室监控',{exact:true}).click()
  await compactTree.getByText('子目录测试',{exact:true}).click()
  await compactTree.getByRole('button',{name:'查看视频：目录摄像头2',exact:true}).waitFor()
  assert.equal(await compactTree.locator('.el-tree-node.is-current > .el-tree-node__content').last().evaluate(el=>getComputedStyle(el).backgroundColor),'rgb(21, 54, 80)')
  assert.equal(previewCalls,beforeTreePreview)
  fail=true;await compactTree.getByRole('button',{name:'加载更多',exact:true}).click()
  await panel.getByRole('alert').filter({hasText:'监控接口测试失败'}).waitFor()
  assert.equal(await compactTree.getByRole('button',{name:'加载更多',exact:true}).count(),1)
  fail=false;await compactTree.getByRole('button',{name:'加载更多',exact:true}).click()
  await compactTree.getByRole('button',{name:'查看视频：摄像头三',exact:true}).waitFor()
  assert.equal(await compactTree.getByRole('button',{name:'加载更多',exact:true}).count(),0)
  assert.equal(await compactTree.getByRole('button',{name:'查看视频：目录摄像头2',exact:true}).count(),1)
  checks.push('dashboard uses one lazy folder/camera tree, hides device codes and unknown status, retries cursor pages and preserves expanded children')
  flvSuccess=false
  const cameraButton=compactTree.getByRole('button',{name:'查看视频：目录摄像头2',exact:true})
  await cameraButton.focus();await page.keyboard.press('Enter')
  const treeDialog=page.getByRole('dialog');await treeDialog.getByRole('alert').filter({hasText:'测试播放授权失败'}).waitFor()
  await page.keyboard.press('Escape');await treeDialog.waitFor({state:'hidden'})
  treeFail=true;await panel.getByRole('button',{name:'刷新设备',exact:true}).click()
  await panel.getByRole('alert').filter({hasText:'目录加载测试失败'}).waitFor()
  treeFail=false;await panel.getByRole('button',{name:'重试目录',exact:true}).click()
  await compactTree.getByText('消控室监控',{exact:true}).waitFor()
  slowDirectory=true;await compactTree.getByText('消控室监控',{exact:true}).click()
  await panel.getByRole('button',{name:'刷新设备',exact:true}).click()
  await compactTree.getByRole('button',{name:'查看视频：测试摄像头一',exact:true}).waitFor()
  await page.waitForTimeout(650);assert.equal(await compactTree.getByRole('button',{name:'查看视频：目录摄像头1',exact:true}).count(),0);slowDirectory=false
  empty=true;await panel.getByRole('button',{name:'刷新设备',exact:true}).click()
  await compactTree.getByText('当前目录暂无摄像头',{exact:true}).waitFor()
  empty=false;longNames=true;await panel.getByRole('button',{name:'刷新设备',exact:true}).click()
  await compactTree.getByText('消控室监控',{exact:true}).click()
  await compactTree.getByText('子目录测试',{exact:true}).click()
  await compactTree.getByRole('button',{name:/查看视频：大厂街道.*2$/}).waitFor()
  checks.push('dashboard keyboard camera activation uses canonical player; refresh ignores stale folder response; error/retry and empty states remain truthful')
  await page.locator('.el-message').waitFor({state:'hidden'}).catch(async()=>{await page.waitForTimeout(3500)})
  await page.screenshot({path:'docs/verification/video-monitor-dashboard.png',fullPage:true})
  await page.setViewportSize({width:390,height:844});await panel.scrollIntoViewIfNeeded()
  const scroll=panel.locator('.monitor-tree-scroll'),footer=panel.locator('.monitor-footer')
  await footer.scrollIntoViewIfNeeded();await page.screenshot({path:'docs/verification/video-monitor-dashboard-narrow.png'})
  assert.ok(await scroll.evaluate(el=>el.scrollHeight>el.clientHeight))
  assert.ok(await scroll.evaluate(el=>el.scrollWidth<=el.clientWidth+1),'long names wrap instead of forcing horizontal scrolling')
  checks.push('compact selected folders keep dark theme; long camera names wrap in narrow panel with one internal scroller and reachable footer')
  await page.setViewportSize({width:1440,height:1000})
  directoryOrdering=true
  const folderNames=key=>compactTree.locator(`[data-key="${key}"] > .el-tree-node__children > .el-tree-node > .el-tree-node__content .monitor-tree-directory > span`).allTextContents()
  const rootFolder=compactTree.locator('[data-key="all:directory:1"] > .el-tree-node__content')
  await panel.getByRole('button',{name:'刷新设备',exact:true}).click()
  await rootFolder.waitFor()
  assert.deepEqual(await folderNames('all'),['消控室监控','厂区监控','办公区监控'])
  assert.equal(await compactTree.locator(':scope > .el-tree-node > .el-tree-node__content .monitor-tree-directory > span').textContent(),'全部视频')
  await rootFolder.click()
  await compactTree.locator('[data-key="all:directory:1:directory:3"]').waitFor()
  assert.deepEqual(await folderNames('all:directory:1'),[' 消控室监控 ','子目录测试','其他子目录'])
  await compactTree.locator('[data-key="all:directory:1:directory:2"] > .el-tree-node__content').click()
  await compactTree.getByText('西侧监控',{exact:true}).waitFor()
  assert.deepEqual(await folderNames('all:directory:1:directory:2'),['西侧监控','东侧监控'])
  await panel.getByRole('button',{name:'刷新设备',exact:true}).click()
  await rootFolder.waitFor()
  assert.deepEqual(await folderNames('all'),['消控室监控','厂区监控','办公区监控'])
  await page.screenshot({path:'docs/verification/video-monitor-directory-priority.png',fullPage:true})
  checks.push('dashboard prioritizes the control-room folder at each sibling level, tolerates surrounding whitespace, preserves other order and root, and reapplies after refresh')
  await panel.getByRole('tab',{name:'查岗管理',exact:true}).click()
  await panel.locator('.inspection-manager').waitFor()
  checks.push('dashboard shares real monitoring and its full-monitor link points to /fire/video')
 }
 permissions=['fire:video:list'];await page.goto(base+'/fire/inspections?tab=video',{waitUntil:'domcontentloaded'});await page.getByRole('region',{name:'真实视频监控'}).locator('.monitor-device').first().waitFor();assert.equal(new URL(page.url()).pathname,'/fire/video');assert.equal(new URL(page.url()).search,'');checks.push('legacy video link redirects to the dedicated page for users with only real video permission')
 if(!live){
  longNames=false
  const tree=page.getByRole('tree',{name:'视频监控目录树'})
  const rootNames=()=>tree.locator(':scope > .el-tree-node > .el-tree-node__content .el-tree-node__label').allTextContents()
  const childNames=id=>tree.locator(`[data-key="${id}"] > .el-tree-node__children > .el-tree-node > .el-tree-node__content .el-tree-node__label`).allTextContents()
  const refreshTree=page.getByRole('button',{name:'重试目录',exact:true})
  await tree.getByText('办公区监控',{exact:true}).waitFor()
  assert.deepEqual(await rootNames(),['消控室监控','厂区监控','办公区监控'])
  await tree.locator('[data-key="1"] > .el-tree-node__content .el-tree-node__expand-icon').click()
  await tree.locator('[data-key="3"]').waitFor()
  assert.deepEqual(await childNames('1'),[' 消控室监控 ','子目录测试','其他子目录'])
  await tree.locator('[data-key="2"] > .el-tree-node__content .el-tree-node__expand-icon').click()
  await tree.getByText('西侧监控',{exact:true}).waitFor()
  assert.deepEqual(await childNames('2'),['西侧监控','东侧监控'])
  await tree.locator('[data-key="1"] > .el-tree-node__content .el-tree-node__label').click()
  await page.getByText(/目录摄像头1$/,{exact:false}).first().waitFor()
  treeFail=true;await page.reload({waitUntil:'domcontentloaded'})
  await page.getByRole('region',{name:'真实视频监控'}).getByRole('alert').filter({hasText:'目录加载测试失败'}).waitFor()
  treeFail=false;await refreshTree.click()
  await tree.getByText('办公区监控',{exact:true}).waitFor()
  assert.deepEqual(await rootNames(),['消控室监控','厂区监控','办公区监控'])
  await page.screenshot({path:`docs/verification/video-monitor-directory-priority${production?'-production-full':'-full'}.png`,fullPage:true})
  await page.setViewportSize({width:390,height:844})
  assert.deepEqual(await rootNames(),['消控室监控','厂区监控','办公区监控'])
  checks.push('full-monitor root and nested directories prioritize the control-room folder, keep other order and camera selection, and reapply after reload/error retry at desktop and narrow widths')
 }
 permissions=[];await page.goto(base+'/fire/video',{waitUntil:'domcontentloaded'});await page.waitForURL('**/401');assert.equal(await page.getByRole('region',{name:'真实视频监控'}).count(),0);checks.push('video route denies access without real video permission even in demo build mode')
 assert.deepEqual(errors,[])
 fs.writeFileSync('docs/verification/video-monitor'+(production?'-production':'')+(process.env.VIDEO_G711==='1'?(relay?'-flv-g711':'-flv-g711-sample'):relay?'-flv-live':live?'-flv-sample':'')+'.json',JSON.stringify({fixtureHttp:true,productionBuild:production,providerFlvSample:live&&!relay,liveFlvRelay:relay,checks,errors},null,2))
 console.log(JSON.stringify(checks,null,2))
 }finally{await browser?.close();server.kill()}
})().catch(e=>{console.error(e);process.exitCode=1})
