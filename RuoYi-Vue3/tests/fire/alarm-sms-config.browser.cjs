const { withAlarmMaintenance } = require('./helpers/alarm-maintenance.cjs')
// Real production-mode Vue, fixture HTTP only. Never calls a live SMS provider.
const { chromium } = require(process.env.PLAYWRIGHT_PATH || 'playwright')
const { spawn } = require('node:child_process')
const assert = require('node:assert/strict'), fs = require('node:fs')
const base = 'http://127.0.0.1:5196', output = '../outputs/alarm-sms-config'
const server = spawn(process.execPath, ['node_modules/vite/bin/vite.js', '--mode', 'production', '--host', '127.0.0.1', '--port', '5196', '--strictPort'], { windowsHide: true, stdio: 'ignore', env: { ...process.env, BROWSER: 'none' } })
;(async () => {
  let browser, page
  const checks = [], errors = []
  let permissions = ['fire:alarms:list', 'fire:alarms:sms'], config = { mobiles: ['14751961702', '18118819985'], revision: 1 }, loadFailure = false, saveFailure = false, writes = [], reads = 0
  try {
    for (let i = 0; i < 100; i++) { try { if ((await fetch(base)).ok) break } catch {} await new Promise(r => setTimeout(r, 100)) }
    browser = await chromium.launch({ executablePath: 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', headless: true })
    const context = await browser.newContext({ viewport: { width: 1440, height: 960 }, reducedMotion: 'reduce' })
    await context.addCookies([{ name: 'Admin-Token', value: 'fixture-only', url: base }])
    await context.addInitScript(() => {
      const nativeFetch = window.fetch.bind(window)
      window.fetch = (url, options) => String(url).endsWith('/stream') ? Promise.resolve(new Response(new ReadableStream({ start(controller) { options.signal.addEventListener('abort', () => controller.close()) } }), { headers: { 'Content-Type': 'text/event-stream' } })) : nativeFetch(url, options)
    })
    withAlarmMaintenance(context)
    await context.route('**/prod-api/**', async route => {
      const request = route.request(), path = new URL(request.url()).pathname.replace('/prod-api', '')
      let body = { code: 200, data: [], rows: [], total: 0 }
      if (path === '/getInfo') body = { code: 200, user: { userId: 22, userName: 'fixture', nickName: '测试人员', avatar: '' }, roles: ['operator'], permissions }
      else if (path === '/getRouters') body = { code: 200, data: [] }
      else if (path === '/fire/alarms/list') body = { code: 200, rows: [{ id: '119:1', name: '真实警情示例', sourceCode: '119', source: '119警情', caseTypeName: '火警扑救', placeName: '测试街道', occurredAt: '2026-12-10 10:00:00', status: '待核验' }], total: 1 }
      else if (path === '/fire/alarms/sms-config') {
        if (request.method() === 'GET') { reads++; body = loadFailure ? { code: 500, msg: '配置加载测试失败' } : { code: 200, data: { ...config } } }
        else {
          assert.equal(request.method(), 'PUT')
          const input = request.postDataJSON(); writes.push(input)
          assert.deepEqual(Object.keys(input).sort(), ['mobiles', 'revision'])
          await new Promise(r => setTimeout(r, 450))
          if (saveFailure) body = { code: 500, msg: '配置保存测试失败' }
          else if (input.revision !== config.revision) body = { code: 500, msg: '配置已被其他人修改，请重新加载后再保存' }
          else { config = { ...input, revision: config.revision + 1 }; body = { code: 200, data: { ...config } } }
        }
      }
      await route.fulfill({ json: body })
    })
    page = await context.newPage(); page.setDefaultTimeout(10000); page.on('pageerror', error => errors.push(error.message))
    await page.goto(base + '/fire/alarms')
    await page.getByText('真实警情示例', { exact: true }).waitFor()
    const button = page.getByRole('button', { name: '火情短信配置', exact: true })
    const dialog = page.getByRole('dialog', { name: '火情短信配置', exact: true })
    const first = dialog.getByRole('textbox', { name: '接收号码1', exact: true }), second = dialog.getByRole('textbox', { name: '接收号码2', exact: true })
    const save = dialog.getByRole('button', { name: '保存配置', exact: true })
    const add = dialog.getByRole('button', { name: '添加接收号码', exact: true })
    const open = async () => { await button.click(); await save.waitFor(); await page.waitForFunction(() => !document.querySelector('.alarm-sms-config .el-dialog__footer .el-button--primary')?.disabled) }
    await open()
    assert.equal(await first.inputValue(), '14751961702'); assert.equal(await second.inputValue(), '18118819985')
    await first.fill('123'); await save.click(); await dialog.getByText('请输入有效的11位手机号码', { exact: true }).waitFor()
    assert.equal(writes.length, 0); assert.equal(await first.evaluate(el => el === document.activeElement), true)
    await first.fill('13800000001'); await second.fill('13800000001'); await save.click(); await dialog.getByText('接收号码不能重复', { exact: true }).first().waitFor(); assert.equal(writes.length, 0)
    await dialog.getByRole('button', { name: '取消', exact: true }).click(); await dialog.waitFor({ state: 'hidden' })
    await open(); assert.equal(await first.inputValue(), '14751961702'); assert.equal(writes.length, 0)
    checks.push('current database numbers load; invalid/duplicate numbers focus validation; cancel does not save')
    await first.fill('13800000001'); await second.fill('13900000002')
    await add.click()
    const third = dialog.getByRole('textbox', { name: '接收号码3', exact: true })
    assert.equal(await third.evaluate(el => el === document.activeElement), true)
    await save.click(); await dialog.getByText('请输入有效的11位手机号码', { exact: true }).waitFor(); assert.equal(writes.length, 0)
    await third.fill('13700000003'); await save.click()
    await page.waitForFunction(() => document.querySelector('.alarm-sms-config .el-button.is-loading'))
    await page.keyboard.press('Escape'); assert.equal(await dialog.isVisible(), true)
    assert.equal(await dialog.getByRole('button', { name: '取消', exact: true }).isDisabled(), true)
    assert.equal(await add.isDisabled(), true)
    assert.equal(await dialog.getByRole('button', { name: '删除接收号码2', exact: true }).isDisabled(), true)
    await save.click({ force: true }); await dialog.waitFor({ state: 'hidden' }); assert.equal(writes.length, 1)
    await page.reload(); await open(); assert.equal(await first.inputValue(), '13800000001'); assert.equal(await second.inputValue(), '13900000002'); assert.equal(await third.inputValue(), '13700000003')
    await dialog.getByRole('button', { name: '删除接收号码2', exact: true }).click()
    assert.equal(await second.inputValue(), '13700000003'); assert.equal(await dialog.getByRole('textbox').count(), 2)
    await save.click(); await dialog.waitFor({ state: 'hidden' }); await open(); assert.equal(await second.inputValue(), '13700000003')
    await dialog.getByRole('button', { name: '删除接收号码1', exact: true }).click(); assert.equal(await first.inputValue(), '13700000003')
    await save.click(); await dialog.waitFor({ state: 'hidden' }); await open(); assert.equal(await dialog.getByRole('textbox').count(), 1)
    checks.push('add third recipient, reject blank row, persist all three; remove middle then reduce to one without losing surviving values; saving blocks edits/duplicate submit/close')
    config = { mobiles: ['13600000001', '13700000002'], revision: config.revision + 1 }
    await first.fill('13500000001'); await save.click(); await dialog.getByRole('alert').filter({ hasText: '配置已被其他人修改' }).waitFor()
    assert.equal(await first.inputValue(), '13500000001')
    await dialog.getByRole('button', { name: '重新加载配置', exact: true }).click(); await page.waitForFunction(() => document.querySelector('.alarm-sms-config input')?.value === '13600000001')
    saveFailure = true; await first.fill('13400000001'); await save.click(); await dialog.getByRole('alert').filter({ hasText: '配置保存测试失败' }).waitFor(); assert.equal(await first.inputValue(), '13400000001'); saveFailure = false
    await first.press('Enter'); await dialog.waitFor({ state: 'hidden' })
    checks.push('conflict and save failure preserve input; explicit reload obtains current revision; Enter retries successfully')
    loadFailure = true; await button.click(); await dialog.getByRole('alert').filter({ hasText: '配置加载测试失败' }).waitFor()
    assert.equal(await dialog.getByRole('textbox').count(), 0); assert.equal(await save.isDisabled(), true); assert.equal(await add.isDisabled(), true)
    loadFailure = false; await dialog.getByRole('button', { name: '重新加载配置', exact: true }).click(); await page.waitForFunction(() => document.querySelector('.alarm-sms-config input')?.value === '13400000001')
    await add.click(); await third.fill('13800000003')
    await page.waitForFunction(() => !document.querySelector('.el-message'))
    fs.mkdirSync(output, { recursive: true }); await page.screenshot({ path: output + '/desktop.png', fullPage: true })
    await page.setViewportSize({ width: 390, height: 844 }); await page.waitForTimeout(150)
    const box = await dialog.boundingBox(); assert.ok(box.x >= 0 && box.x + box.width <= 391)
    await save.scrollIntoViewIfNeeded(); assert.equal(await save.isVisible(), true)
    await page.screenshot({ path: output + '/mobile.png', fullPage: true })
    await dialog.getByRole('button', { name: '取消', exact: true }).click()
    checks.push('failed load shows no invented phone defaults and has retry; dialog and save controls fit mobile')
    await open()
    while (await dialog.getByRole('textbox').count()) await dialog.getByRole('button', { name: '删除接收号码1', exact: true }).click()
    await dialog.getByText('未配置接收号码，保存后将暂停后续新火情短信通知。', { exact: true }).waitFor()
    await save.click(); await dialog.waitFor({ state: 'hidden' }); assert.deepEqual(config.mobiles, [])
    await page.reload(); await open(); assert.equal(await dialog.getByRole('textbox').count(), 0)
    await add.focus(); await add.press('Enter'); await first.fill('13800000099')
    assert.equal(await first.evaluate(el => el === document.activeElement), true)
    await save.click(); await dialog.waitFor({ state: 'hidden' }); assert.deepEqual(config.mobiles, ['13800000099'])
    checks.push('clear all recipients with visible pause explanation; empty list survives reload; keyboard add restores one recipient')
    config = { mobiles: Array.from({ length: 100 }, (_, i) => '1380000' + String(i).padStart(4, '0')), revision: config.revision + 1 }
    await open(); assert.equal(await dialog.getByRole('textbox').count(), 100); assert.equal(await add.isDisabled(), true)
    const last = dialog.getByRole('textbox', { name: '接收号码100', exact: true }); await last.scrollIntoViewIfNeeded(); assert.equal(await last.inputValue(), config.mobiles[99])
    const saveBox = await save.boundingBox(); assert.ok(saveBox.y >= 0 && saveBox.y + saveBox.height <= 844)
    await dialog.getByRole('button', { name: '删除接收号码50', exact: true }).click(); assert.equal(await add.isEnabled(), true)
    await save.click(); await dialog.waitFor({ state: 'hidden' }); await open()
    assert.equal(await dialog.getByRole('textbox').count(), 99); assert.equal(config.mobiles.includes('13800000049'), false)
    await dialog.getByRole('button', { name: '取消', exact: true }).click()
    checks.push('100 recipients stay bounded with reachable mobile footer; limit disables add; delete and persist from long list')
    permissions = ['fire:alarms:list']; const before = reads
    await page.reload(); await page.getByText('真实警情示例', { exact: true }).waitFor()
    assert.equal(await button.count(), 0); assert.equal(reads, before)
    assert.deepEqual(errors, [])
    checks.push('ordinary record viewers have no config entry and make no config API request')
    fs.writeFileSync(output + '/browser.json', JSON.stringify({ productionMode: true, actualVue: true, fixtureHTTP: true, liveSmsSent: false, checks, writes: writes.length, errors }, null, 2))
    console.log(checks.join('\n'))
  } catch (error) { fs.mkdirSync(output, { recursive: true }); await page?.screenshot({ path: output + '/failure.png', fullPage: true }).catch(() => {}); throw error }
  finally { await browser?.close(); server.kill() }
})().catch(error => { console.error(error); process.exitCode = 1 })
