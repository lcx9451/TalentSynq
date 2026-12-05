import http from './http'
import { downloadFile } from './http'

const base = '/candidate/resumes'

export const createResume = (data: { title: string; baseInfo?: string; summary?: string }) => http.post(base, data)
export const listMyResumes = () => http.get(base + '/my')
export const getResume = (id: number | string) => http.get(base + '/' + id)
export const updateResume = (id: number | string, data: any) => http.put(base + '/' + id, data)
export const deleteResume = (id: number | string) => http.delete(base + '/' + id)
export const addResumeItem = (id: number | string, data: { type: string; content: string }) => http.post(base + '/' + id + '/items', data)
export const updateResumeItem = (id: number | string, itemId: number, data: { content: string }) => http.put(base + '/' + id + '/items/' + itemId, data)
export const sortResumeItem = (id: number | string, itemId: number, sort: number) => http.put(base + '/' + id + '/items/' + itemId + '/sort', { sort })
export const deleteResumeItem = (id: number | string, itemId: number) => http.delete(base + '/' + id + '/items/' + itemId)
export const addSkill = (id: number | string, data: { name: string; level?: string }) => http.post(base + '/' + id + '/skills', data)
export const saveSkills = (id: number | string, skills: { name: string; level?: string }[]) => http.put(base + '/' + id + '/skills', skills)
export const deleteSkill = (id: number | string, skillId: number) => http.delete(base + '/' + id + '/skills/' + skillId)
export const uploadResume = (formData: FormData) => http.post(base + '/upload', formData, { headers: { 'Content-Type': 'multipart/form-data' } })
/** 解析失败/中断后复用已上传原件重跑，返回新的 taskId */
export const reparseResume = (id: number | string) => http.post(base + '/' + id + '/reparse')
export const optimizeResume = (id: number | string, data: any = {}) => http.post(base + '/' + id + '/optimize', data)
export const applySuggestion = (id: number | string, data: { module: string; original?: string; optimized: string }) => http.post(base + '/' + id + '/apply-suggestion', data)
export const listSnapshots = (id: number | string) => http.get(base + '/' + id + '/snapshots')
export const restoreSnapshot = (snapshotId: number) => http.post(base + '/snapshots/' + snapshotId + '/restore')
export const scoreResume = (id: number | string) => http.post(base + '/' + id + '/score')
export const downloadResumePdf = (id: number | string) => downloadFile(base + '/' + id + '/export/pdf', '简历.pdf')
export const hrGetResume = (resumeId: number) => http.get('/hr/resumes/' + resumeId)
