import http from './http'

export interface Task { id: number; type: string; bizId: number; status: string; result: string; error: string }

export const getTask = (id: number | string) => http.get('/common/tasks/' + id)

/**
 * 统一后端任务接口的返回形态：裸 taskId（R<Long>）/ {taskId} / {taskIds:[]}。
 * 后端两种风格并存（历史遗留），前端在这里收口，避免各页面各写一套判断。
 */
export function taskIdOf(resp: any): number | null {
  if (resp == null) return null
  if (typeof resp === 'number') return resp
  if (Array.isArray(resp)) return resp.length ? resp[0] : null
  if (Array.isArray(resp.taskIds)) return resp.taskIds.length ? resp.taskIds[0] : null
  return resp.taskId ?? null
}

/**
 * 轮询异步任务直到 DONE / FAILED。
 * interval 轮询间隔(ms)；maxAttempts 兜底上限，防止任务异常时无限轮询。
 */
export function pollTask(id: number | string, interval = 1500, maxAttempts = 200): Promise<Task> {
  return new Promise((resolve, reject) => {
    let attempts = 0
    let timer: any = null
    const tick = async () => {
      attempts++
      if (attempts > maxAttempts) {
        clearInterval(timer)
        reject(new Error('任务处理超时，请稍后刷新查看结果'))
        return
      }
      try {
        const task: any = await getTask(id)
        if (task.status === 'DONE') { clearInterval(timer); resolve(task) }
        else if (task.status === 'FAILED') { clearInterval(timer); reject(new Error(task.error || '任务失败')) }
      } catch (e) {
        clearInterval(timer)
        reject(e)
      }
    }
    tick()
    timer = setInterval(tick, interval)
  })
}
