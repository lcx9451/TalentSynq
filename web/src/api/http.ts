import axios from 'axios'
import { ElMessage } from 'element-plus'

const http = axios.create({ baseURL: '/api', timeout: 120000 })

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('zhida_token')
  if (token) config.headers.Authorization = 'Bearer ' + token
  return config
})

http.interceptors.response.use(
  (res) => {
    if (res.config.responseType === 'blob') return res
    const body = res.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) return body.data
      ElMessage.error(body.message || '请求失败')
      return Promise.reject(new Error(body.message))
    }
    return body
  },
  (err) => {
    if (err.response?.status === 401) {
      localStorage.removeItem('zhida_token')
      localStorage.removeItem('zhida_user')
      if (location.pathname !== '/login') location.href = '/login'
    } else {
      ElMessage.error(err.response?.data?.message || err.message || '网络异常')
    }
    return Promise.reject(err)
  }
)

export default http

export function downloadFile(url: string, defaultName = 'download') {
  return http.get(url, { responseType: 'blob' }).then((res: any) => {
    const blob = new Blob([res.data])
    const dispo = res.headers?.['content-disposition'] || ''
    const m = dispo.match(/filename\*=UTF-8''([^;]+)/i) || dispo.match(/filename="?([^";]+)"?/i)
    const name = m ? decodeURIComponent(m[1]) : defaultName
    const a = document.createElement('a')
    a.href = URL.createObjectURL(blob)
    a.download = name
    a.click()
    URL.revokeObjectURL(a.href)
  })
}

export function upload(url: string, formData: FormData) {
  return http.post(url, formData, { headers: { 'Content-Type': 'multipart/form-data' } })
}
