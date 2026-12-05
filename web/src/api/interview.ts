import http from './http'
import { downloadFile } from './http'
import { readSse } from './sse'

const base = '/candidate/interviews/sessions'

export const questionTags = () => http.get('/candidate/questions/tags')
export const createSession = (data: { positionId?: number; direction?: string }) => http.post(base, data)
export const listSessions = (params?: any) => http.get(base, { params })
export const getSession = (id: number | string) => http.get(base + '/' + id)
/** 参考答案要点：首次调用才真正生成，之后直接读库，同一题不会重复烧 token。 */
export const getAnswerPoints = (id: number | string, seq: number) => http.get(base + '/' + id + '/qa/' + seq + '/points')
export const answerQuestion = (id: number | string, data: { answerText: string; durationSec?: number; seq?: number }) => http.post(base + '/' + id + '/answer', data)

/**
 * 流式答题：服务端用 SSE 边生成 AI 点评边推，点评逐字回调给 onDelta。
 *
 * 这里没用 EventSource：它只支持 GET 且不能带自定义请求头，而本接口要 POST 提交答案、
 * 还要带 JWT。所以用 fetch + ReadableStream 手工解析 SSE 帧（event: / data: / 空行分隔）。
 *
 * @returns 与一次性接口完全一致的 AnswerResp（feedback / nextQuestion / finished）
 */
export async function answerQuestionStream(
  id: number | string,
  data: { answerText: string; durationSec?: number; seq?: number },
  onDelta?: (text: string) => void
): Promise<{ feedback?: string; nextQuestion?: any; finished?: boolean }> {
  const token = localStorage.getItem('zhida_token')
  const resp = await fetch('/api' + base + '/' + id + '/answer/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      ...(token ? { Authorization: 'Bearer ' + token } : {})
    },
    body: JSON.stringify(data)
  })
  if (!resp.ok) {
    throw new Error('请求失败（' + resp.status + '）')
  }

  let result: any = null
  let errorMessage = ''
  await readSse(resp, ({ event, data }) => {
    if (event === 'delta') {
      try {
        const obj = JSON.parse(data)
        if (obj && typeof obj.text === 'string' && obj.text) onDelta?.(obj.text)
      } catch { /* 半个 JSON 之类的坏帧直接跳过，不影响后续 */ }
    } else if (event === 'done') {
      try { result = JSON.parse(data) } catch { errorMessage = '结果解析失败' }
    } else if (event === 'error') {
      try { errorMessage = JSON.parse(data).message || 'AI 服务异常，请重试' } catch { errorMessage = 'AI 服务异常，请重试' }
    }
  })

  if (errorMessage) throw new Error(errorMessage)
  if (!result) throw new Error('连接中断，未收到完整结果，请重试')
  return result
}
export const finishSession = (id: number | string, formData?: FormData) =>
  formData
    ? http.post(base + '/' + id + '/finish', formData, { headers: { 'Content-Type': 'multipart/form-data' } })
    : http.post(base + '/' + id + '/finish')
export const abandonSession = (id: number | string) => http.post(base + '/' + id + '/abandon')
export const getReport = (id: number | string) => http.get(base + '/' + id + '/report')
export const downloadReport = (id: number | string) => downloadFile(base + '/' + id + '/report/export', '面试评估报告.pdf')

// 兼容别名（不同页面可能使用不同函数名）
export const answer = answerQuestion
export const finish = finishSession
export const abandon = abandonSession
export const report = getReport
