// 前端功能演示录像：Playwright 页面级录屏（只录浏览器画面，不录桌面、不抢屏）
// 用法：node scripts/demo.mjs
import { chromium } from 'playwright-core'
import { spawnSync } from 'node:child_process'
import { existsSync, unlinkSync, statSync, mkdirSync, readdirSync, rmSync } from 'node:fs'

const CHROME = 'C:\\Users\\lcx94\\AppData\\Local\\Google\\Chrome\\Application\\chrome.exe'
const FFMPEG = 'D:\\SOP\\SOP-AI-2026.11.30\\ffmpeg.exe'
const OUT = 'D:\\Desktop\\ZhiDa-AI\\前端功能演示.mp4'
const VID_DIR = 'D:\\Desktop\\ZhiDa-AI\\web\\scripts\\_vid'
const BASE = 'http://localhost:5180'
const wait = (ms) => new Promise((r) => setTimeout(r, ms))

const step = async (name, fn) => {
  try {
    await fn()
    console.log('[OK]  ' + name)
  } catch (e) {
    console.log('[SKIP] ' + name + ' -> ' + (e && e.message ? e.message.split('\n')[0] : e))
  }
}


const browser = await chromium.launch({
  executablePath: CHROME,
  headless: true,
  args: [
    '--disable-blink-features=AutomationControlled',
    '--no-first-run',
    '--no-default-browser-check',
    '--autoplay-policy=no-user-gesture-required',
    '--use-fake-ui-for-media-stream',
    '--use-fake-device-for-media-stream'
  ]
})
// 页面级录屏：只录浏览器渲染内容，和桌面窗口互不干扰
if (existsSync(VID_DIR)) rmSync(VID_DIR, { recursive: true, force: true })
mkdirSync(VID_DIR, { recursive: true })
const ctx = await browser.newContext({
  viewport: { width: 1920, height: 1080 },
  recordVideo: { dir: VID_DIR, size: { width: 1920, height: 1080 } },
  permissions: ['camera', 'microphone']
})
const page = await ctx.newPage()
page.on('dialog', (d) => d.accept().catch(() => {}))

async function glide(x, y) {
  await page.mouse.move(x, y, { steps: 20 })
  await wait(120)
}
async function hoverText(text) {
  const el = page.getByText(text, { exact: false }).first()
  await el.waitFor({ state: 'visible', timeout: 8000 })
  const box = await el.boundingBox()
  if (box) await glide(box.x + box.width / 2, box.y + box.height / 2)
}

// 录屏从 context 创建即开始，先把首页加载好再开始演示
await page.goto(BASE + '/login', { waitUntil: 'networkidle' })
await wait(2600)
console.log('[REC] start')

// 1. 登录
await step('登录', async () => {
  await page.getByPlaceholder('用户名').click()
  await page.getByPlaceholder('用户名').fill('candidate')
  await wait(600)
  await page.getByPlaceholder('密码').click()
  await page.getByPlaceholder('密码').fill('123456')
  await wait(700)
  await page.getByRole('button', { name: /登\s*录/ }).click()
  await page.waitForURL('**/candidate/**', { timeout: 15000 })
  await wait(3000)
})

// 2. 简历工作台
await step('简历列表', async () => {
  await page.goto(BASE + '/candidate/resumes', { waitUntil: 'networkidle' })
  await wait(2600)
  await hoverText('AI助手')
  await wait(1000)
})

// 3. AI 评分 + 优化建议（真实调用）
await step('AI 评分', async () => {
  await page.getByRole('button', { name: 'AI助手' }).first().click()
  await page.waitForSelector('.el-button:has-text("生成优化建议")', { timeout: 15000 })
  await wait(2200)
  try { await hoverText('生成优化建议') } catch (e) { /* hover 失败也照常点 */ }
  await page.getByRole('button', { name: '生成优化建议' }).click()
  await wait(10500)
  await page.mouse.wheel(0, 260)
  await wait(2800)
  try { await hoverText('开始评分') } catch (e) { /* hover 失败也照常点 */ }
  await page.getByRole('button', { name: '开始评分' }).click()
  await wait(10500)
  await page.mouse.wheel(0, 300)
  await wait(3000)
  await page.mouse.wheel(0, 260)
  await wait(2600)
})

// 4. 结构化编辑
await step('简历编辑', async () => {
  await page.goto(BASE + '/candidate/resumes', { waitUntil: 'networkidle' })
  await wait(1600)
  await page.getByRole('button', { name: '编辑' }).first().click()
  await wait(3400)
  await page.mouse.wheel(0, 440)
  await wait(2600)
})

// 5. 职位广场
await step('职位广场', async () => {
  await page.goto(BASE + '/candidate/jobs', { waitUntil: 'networkidle' })
  await wait(2800)
  await page.mouse.wheel(0, 320)
  await wait(2200)
})

// 6. 建面试（绑定简历）
await step('开始面试', async () => {
  await page.goto(BASE + '/candidate/interviews', { waitUntil: 'networkidle' })
  await wait(2400)
  await page.getByRole('button', { name: /开始新面试|立即开始第一场/ }).first().click()
  await wait(2200)
  const sel = page.locator('.el-dialog .el-select').first()
  await sel.click()
  await wait(1200)
  // 选一份 Java 后端简历，让后续追问的技术题与简历方向对得上
  const items = page.locator('.el-select-dropdown__item:visible')
  const n = await items.count()
  let picked = false
  for (let i = 0; i < n; i++) {
    const txt = await items.nth(i).innerText()
    if (/Java/.test(txt)) { await items.nth(i).click(); picked = true; console.log('[INFO] 选简历: ' + txt); break }
  }
  if (!picked && n > 0) await items.nth(0).click()
  await wait(1500)
  await page.getByRole('button', { name: '开始面试' }).click()
  await page.waitForURL('**/room', { timeout: 25000 })
  await wait(3600)
})

// 7. 答题 + SSE 流式点评（答案按当前题干选题，避免答偏）
await step('面试答题（SSE 流式点评）', async () => {
  let lastQuestion = ''
  // 等题干变成本题（AI 出下一问有延迟），拿不到新题就不答，避免重复作答同一题
  async function waitQuestion(prev, timeoutMs) {
    const deadline = Date.now() + timeoutMs
    while (Date.now() < deadline) {
      const t = await page.locator('.panel .question').first().innerText().catch(() => '')
      if (t && t !== prev) return t
      await wait(700)
    }
    return ''
  }
  async function answerOne(round) {
    await page.waitForSelector('.answer-box textarea', { state: 'visible', timeout: 20000 })
    await wait(round === 1 ? 4200 : 1200) // 首问多等一会，让"摄像头不可用"提示自然消失
    let question = ''
    if (round === 1) {
      question = await page.locator('.panel .question').first().innerText().catch(() => '')
    } else {
      question = await waitQuestion(lastQuestion, 15000)
      if (!question) { console.log('[INFO] 第' + round + '问未出现，跳过'); return false }
    }
    lastQuestion = question
    const q = question.replace(/\s+/g, '')
    let answer
    if (/窗口|一小时|实时|间隙|延迟|准实时/.test(q)) {
      answer = '结论：把对账从小时级压到准实时，靠延迟消息加前缀校验。展开：预扣流水上带过期时间和业务幂等号，落库确认前库存只做预占不参与售卖；扣减时对同一 SKU 串行化处理；再用延迟消息在 30 秒和 2 分钟各触发一次校验，未确认的预占先释放、允许用户重试下单，重试靠幂等号保证不会重复扣减。总结：一致性靠缩短窗口加幂等兜底，把一小时的空档压到分钟级，超卖窗口基本消除。'
    } else if (/补偿|对账|最终一致|落库失败|消息丢失|回写失败/.test(q)) {
      answer = '结论：本地消息表加定时对账兜底，保证预扣与落库最终一致。展开：预扣时同库写一条扣减流水、状态为待确认，订单落库和流水置成功放进同一事务；消息丢失时用定时任务扫超时未确认的流水，回查订单是否真的生成，没生成就把 Redis 库存回滚；每小时跑一次对账，比对 Redis 预扣量和数据库已确认量，差额自动修正并告警。总结：先保证不超卖，再保证不虚占，两道兜底把最终一致性落到可运维的机制上。'
    } else if (/SSE|WebSocket|长连接|推送/.test(q)) {
      answer = '结论：走一条长连接由服务端单向推送，断线靠浏览器自动重连加 Last-Event-ID 续传。展开：建连时前端带 token 建立 EventSource，服务端以 text/event-stream 保持连接、逐条写事件；每 15 秒发一次心跳注释防止网关超时断开；断线后浏览器自动重连并携带最后事件 ID，服务端按序号补发漏掉的分片。总结：这个场景只需要服务端到客户端的单向流，不需要双向通道，所以选 SSE 而不是 WebSocket，实现更轻，还能复用 HTTP 鉴权和网关。'
    } else if (/Redis|库存|扣减|缓存|超卖/.test(q)) {
      answer = '结论：用 Hash 存 SKU 维度的可售库存，扣减走 Lua 脚本保证原子性。展开：活动开始前把库存预热进 Redis，按活动分片存字段；扣减时 Lua 完成库存判断、自减和写入预扣流水三步；订单落库成功后异步回写数据库，失败走上游补偿回滚；数据库侧用版本号乐观锁加唯一索引兜住重复提交。总结：Redis 扛并发、数据库保一致，中间靠预扣流水对账，避免超卖和数据错账。'
    } else if (/索引|SQL|慢查询|数据库|优化|性能/.test(q)) {
      answer = '结论：先用慢日志定位到几条走全表的 SQL，再做针对性改造。展开：给高频条件补联合索引并调整字段顺序，把大表按时间拆冷热，读多写少的明细加一层本地缓存，深分页改成游标。总结：改造后同等压测下单接口 QPS 提升七成，P99 从 800ms 降到 200ms，也沉淀了先定位再优化的排查流程。'
    } else if (/线程|JVM|GC|并发|锁/.test(q)) {
      answer = '结论：先看现象再定位到具体线程栈和 GC 日志，不靠猜。展开：用 jstack 抓阻塞点，用 GC 日志确认是否有频繁 Full GC，再结合压测复现；针对锁竞争把粗粒度锁拆细、把热点计数改成无锁累加。总结：调整后接口 RT 抖动明显收敛，长尾请求基本消失。'
    } else {
      answer = '结论：这个点我按背景、动作、结果三段来讲。展开：先说明当时的业务量和瓶颈在哪里，再讲我做的方案选型和取舍理由，最后给量化结果和复盘。总结：方案上线后核心指标有明确提升，过程中也沉淀了可复用的排查和验证流程。'
    }
    console.log('[INFO] 第' + round + '问题干: ' + (question || '(未读到)').slice(0, 40))
    const ta = page.locator('.answer-box textarea').first()
    // 先清空，避免上一题内容残留被追加进来
    try { await ta.fill('', { timeout: 4000 }) } catch (e) { /* 清不掉就走整体赋值 */ }
    let typed = false
    try {
      await ta.click({ force: true, timeout: 6000 })
      await ta.pressSequentially(answer, { delay: 22, timeout: 20000 })
      typed = true
    } catch (e) {
      console.log('[INFO] 改用脚本赋值: ' + e.message.split('\n')[0])
    }
    if (!typed) {
      await page.evaluate((text) => {
        const t = document.querySelector('.answer-box textarea')
        const setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value').set
        setter.call(t, text)
        t.dispatchEvent(new Event('input', { bubbles: true }))
      }, answer)
    }
    await wait(1300)
    await hoverText('提交回答')
    await page.getByRole('button', { name: '提交回答' }).click()
    await wait(11500)
    await page.mouse.wheel(0, 260)
    await wait(3200)
  }
  await answerOne(1)
  await answerOne(2)
  // 正式结束面试，让评估报告只包含已答的题目
  await hoverText('结束面试')
  await page.getByRole('button', { name: '结束面试' }).click()
  await wait(1600)
  const okBtn = page.locator('.el-message-box__btns .el-button--primary').last()
  if (await okBtn.count()) { await okBtn.click() }
  await wait(8000)
})

// 8. 答题报告（结束面试后可能已自动跳转，未跳再手动进入）
await step('答题报告', async () => {
  if (!/answers/.test(page.url())) {
    const id = page.url().match(/interviews\/(\d+)/)?.[1]
    if (id) await page.goto(BASE + '/candidate/interviews/' + id + '/answers', { waitUntil: 'networkidle' })
  }
  await wait(4000)
  await page.mouse.wheel(0, 300)
  await wait(3400)
  // 进入综合评估报告（维度评分 + 亮点/不足/建议）
  await page.mouse.wheel(0, -800)
  await wait(1400)
  const repBtn = page.getByRole('button', { name: /查看综合评估报告/ })
  if (await repBtn.count()) {
    await hoverText('查看综合评估报告')
    await repBtn.click()
    await page.waitForURL('**/report', { timeout: 15000 })
    await wait(5200)
    await page.mouse.wheel(0, 300)
    await wait(3000)
  }
})

// 9. HR 筛选池（硬过滤判定 + AI 评语）
await step('HR 筛选池', async () => {
  await page.goto(BASE + '/login', { waitUntil: 'networkidle' })
  await page.evaluate(() => localStorage.clear())
  await page.goto(BASE + '/login', { waitUntil: 'networkidle' })
  await wait(1400)
  await page.getByPlaceholder('用户名').fill('hr')
  await page.getByPlaceholder('密码').fill('123456')
  await page.getByRole('button', { name: /登\s*录/ }).click()
  await wait(4200)
  await page.goto(BASE + '/hr/positions', { waitUntil: 'networkidle' })
  await wait(2600)
  // 优先挑有候选人的职位（Java 后端），避免进入空筛选池
  const targetRow = page.locator('.el-table__body tr', { hasText: 'Java' }).first()
  const rowCount = await targetRow.count()
  const clickRow = rowCount ? targetRow : page.locator('.el-table__body tr').first()
  await clickRow.getByRole('button', { name: '筛选池' }).click()
  await page.waitForURL('**/pipeline', { timeout: 15000 })
  await wait(3600)
  const row = page.locator('.el-table__body tr').first()
  const filterTag = row.locator('td').nth(6).locator('.el-tag').first()
  if (await filterTag.count()) {
    const b = await filterTag.boundingBox()
    if (b) { await glide(b.x + b.width / 2, b.y + b.height / 2); await wait(3400) }
  }
  const cmt = page.getByRole('button', { name: '查看评语' }).first()
  if (await cmt.count()) {
    const b = await cmt.boundingBox()
    if (b) { await glide(b.x + b.width / 2, b.y + b.height / 2); await wait(4200) }
  }
  await page.mouse.wheel(0, 200)
  await wait(2600)
})

// 10. 管理端大盘
await step('管理端数据大盘', async () => {
  await page.goto(BASE + '/login', { waitUntil: 'networkidle' })
  await page.evaluate(() => localStorage.clear())
  await page.goto(BASE + '/login', { waitUntil: 'networkidle' })
  await wait(1200)
  await page.getByPlaceholder('用户名').fill('admin')
  await page.getByPlaceholder('密码').fill('123456')
  await page.getByRole('button', { name: /登\s*录/ }).click()
  await wait(4200)
  await page.goto(BASE + '/admin/dashboard', { waitUntil: 'networkidle' })
  await wait(3800)
  await page.mouse.wheel(0, 180)
  await wait(3400)
})

await wait(1500)
console.log('[REC] stop')
await ctx.close()      // 关闭 context 才会把录屏写入磁盘
await browser.close()

const webms = readdirSync(VID_DIR).filter((f) => f.endsWith('.webm'))
if (!webms.length) {
  console.log('[FAIL] 没有生成录屏文件')
  process.exitCode = 2
} else {
  const src = VID_DIR + '\\' + webms[0]
  const r = spawnSync(FFMPEG, [
    '-y', '-i', src,
    '-c:v', 'libx264', '-preset', 'medium', '-crf', '22',
    '-pix_fmt', 'yuv420p', '-r', '25', '-movflags', '+faststart', OUT
  ], { encoding: 'utf8' })
  if (r.status === 0 && existsSync(OUT) && statSync(OUT).size > 1024 * 1024) {
    console.log('[DONE] ' + OUT + '  (' + (statSync(OUT).size / 1048576).toFixed(2) + ' MB)')
  } else {
    console.log('[FAIL] 转码失败: ' + (r.stderr || '').slice(-400))
    process.exitCode = 2
  }
}
