import http from './http'

export const listUsers = (params: any) => http.get('/admin/users', { params })
export const updateUser = (id: number, data: any) => http.put('/admin/users/' + id, data)
export const deleteUser = (id: number) => http.delete('/admin/users/' + id)

export const listQuestions = (params: any) => http.get('/admin/questions', { params })
export const saveQuestion = (data: any) => http.post('/admin/questions', data)
export const updateQuestion = (id: number, data: any) => http.put('/admin/questions/' + id, data)
export const deleteQuestion = (id: number) => http.delete('/admin/questions/' + id)

export const listLlmConfigs = () => http.get('/admin/llm-configs')
export const saveLlmConfig = (data: any) => http.post('/admin/llm-configs', data)
export const updateLlmConfig = (id: number, data: any) => http.put('/admin/llm-configs/' + id, data)
export const enableLlmConfig = (id: number) => http.put('/admin/llm-configs/' + id + '/enable')
export const disableLlmConfig = (id: number) => http.put('/admin/llm-configs/' + id + '/disable')
export const deleteLlmConfig = (id: number) => http.delete('/admin/llm-configs/' + id)
export const testLlmConfig = (id: number) => http.post('/admin/llm-configs/' + id + '/test')

export const statsOverview = () => http.get('/admin/stats/overview')
export const statsInterviewTrend = () => http.get('/admin/stats/interview-trend')
export const statsApplicationStatus = () => http.get('/admin/stats/application-status')
export const statsInterviewDims = () => http.get('/admin/stats/interview-dims')
export const statsTalentFacets = (top = 8) => http.get('/admin/stats/talent-facets', { params: { top } })

// AI 调用日志
export const listAiLogs = (params: any) => http.get('/admin/ai-logs', { params })
export const aiLogSummary = () => http.get('/admin/ai-logs/summary')

// 系统设置
export const listSettings = () => http.get('/admin/settings')
export const saveSettings = (data: Record<string, string>) => http.put('/admin/settings', data)
