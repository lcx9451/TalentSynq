import http from './http'

export interface Task { id: number; type: string; bizId: number; status: string; result: string; error: string }

export const getTask = (id: number | string) => http.get('/common/tasks/' + id)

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
