import http from './http'

export const listJobs = (params: any) => http.get('/candidate/jobs', { params })
export const getJob = (id: number | string) => http.get('/candidate/jobs/' + id)
export const applyJob = (id: number | string, data: { resumeId: number }) => http.post('/candidate/jobs/' + id + '/apply', data)
export const myApplications = () => http.get('/candidate/jobs/my-applications')

export const listMyPositions = (params: any) => http.get('/hr/positions', { params })
export const getPosition = (id: number | string) => http.get('/hr/positions/' + id)
export const savePosition = (data: any) => http.post('/hr/positions', data)
export const updatePosition = (id: number | string, data: any) => http.put('/hr/positions/' + id, data)
export const deletePosition = (id: number | string) => http.delete('/hr/positions/' + id)
export const parseJd = (id: number | string) => http.post('/hr/positions/' + id + '/parse-jd')
export const listPositionApplications = (positionId: number | string, params: any) => http.get('/hr/positions/' + positionId + '/applications', { params })
export const uploadResumes = (positionId: number | string, formData: FormData) => http.post('/hr/positions/' + positionId + '/resumes/upload', formData, { headers: { 'Content-Type': 'multipart/form-data' } })
// 后端 HR 申请端点嵌套在职位路径下
export const aiComment = (positionId: number | string, applicationId: number) => http.post('/hr/positions/' + positionId + '/applications/' + applicationId + '/ai-comment')
export const aiCommentBatch = (positionId: number | string, applicationIds: number[]) => http.post('/hr/positions/' + positionId + '/applications/ai-comment-batch', { applicationIds })
export const setApplicationStatus = (positionId: number | string, id: number, data: { status: string; hrRemark?: string }) => http.put('/hr/positions/' + positionId + '/applications/' + id + '/status', data)
export const getApplicationDetail = (positionId: number | string, id: number) => http.get('/hr/positions/' + positionId + '/applications/' + id)
