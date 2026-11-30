import http from './http'
import { downloadFile } from './http'

const base = '/candidate/interviews/sessions'

export const questionTags = () => http.get('/candidate/questions/tags')
export const createSession = (data: { positionId?: number; direction?: string }) => http.post(base, data)
export const listSessions = (params?: any) => http.get(base, { params })
export const getSession = (id: number | string) => http.get(base + '/' + id)
export const answerQuestion = (id: number | string, data: { answerText: string; durationSec?: number }) => http.post(base + '/' + id + '/answer', data)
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
