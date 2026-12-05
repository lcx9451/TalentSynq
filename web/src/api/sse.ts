/**
 * 极简 SSE 客户端解析器。
 *
 * 为什么不用 EventSource：它只支持 GET、不能带自定义请求头，而面试答题要 POST 提交答案、
 * 还要带 JWT。所以这里用 fetch + ReadableStream 自己按 SSE 规范切帧。
 *
 * 协议要点（只实现本项目用到的部分）：
 * - 帧之间用空行分隔（`\n\n`，容忍 `\r\n`）
 * - `event:` 指定事件名，省略时为 `message`
 * - `data:` 可多行，按 `\n` 拼回
 * - 以 `:` 开头的是注释（心跳），忽略
 */
export interface SseFrame {
  event: string
  data: string
}

/** 解析单个 SSE 帧；没有 data 行（纯注释/心跳）返回 null。 */
export function parseSseFrame(frame: string): SseFrame | null {
  let event = 'message'
  const dataLines: string[] = []
  for (const rawLine of frame.split('\n')) {
    const line = rawLine.replace(/\r$/, '')
    if (!line || line.startsWith(':')) continue
    if (line.startsWith('event:')) event = line.slice(6).trim()
    else if (line.startsWith('data:')) dataLines.push(line.slice(5).replace(/^ /, ''))
  }
  if (!dataLines.length) return null
  return { event, data: dataLines.join('\n') }
}

/**
 * 读完整个 SSE 响应，逐帧回调。
 *
 * 注意 decoder 要用 `{ stream: true }`：UTF-8 的一个汉字可能被切在两个 chunk 边界上，
 * 不带这个参数会出现乱码。
 */
export async function readSse(
  response: Response,
  onFrame: (frame: SseFrame) => void
): Promise<void> {
  if (!response.body) throw new Error('当前浏览器不支持流式响应')
  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  for (;;) {
    const { value, done } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })
    let idx = buffer.indexOf('\n\n')
    while (idx >= 0) {
      const frame = parseSseFrame(buffer.slice(0, idx))
      if (frame) onFrame(frame)
      buffer = buffer.slice(idx + 2)
      idx = buffer.indexOf('\n\n')
    }
  }
  if (buffer.trim()) {
    const frame = parseSseFrame(buffer)
    if (frame) onFrame(frame)
  }
}
