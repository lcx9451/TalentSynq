import axios, { type AxiosRequestConfig, type AxiosResponse } from 'axios'
import { ElMessage } from 'element-plus'

/**
 * 统一请求封装。
 *
 * 关键点：响应拦截器已经把 { code, message, data } 里的 data 拆出来返回了，
 * 调用方拿到的是业务数据本身，不是 AxiosResponse。这里用 HttpClient 把类型对齐——
 * 否则每个调用点都会报 "AxiosResponse 不能赋给 any[]"，以前靠 strict:false 混过去，类型检查一开就露馅。
 *
 * 例外：responseType='blob' 时拦截器原样返回 AxiosResponse（下载需要 headers 里的文件名）。
 */
const instance = axios.create({ baseURL: '/api', timeout: 120000 })

instance.interceptors.request.use((config) => {
  const token = localStorage.getItem('zhida_token')
  if (token) config.headers.Authorization = 'Bearer ' + token
  return config
})

instance.interceptors.response.use(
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

/** 拦截器解包后的请求接口：方法签名返回业务数据。 */
export interface HttpClient {
  get<T = any>(url: string, config?: AxiosRequestConfig): Promise<T>
  delete<T = any>(url: string, config?: AxiosRequestConfig): Promise<T>
  post<T = any>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T>
  put<T = any>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T>
  patch<T = any>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T>
  request<T = any>(config: AxiosRequestConfig): Promise<T>
}

const http = instance as unknown as HttpClient

export default http

/** 下载文件：blob 响应不解包，需要从 AxiosResponse 里取 headers 与二进制体。 */
export function downloadFile(url: string, defaultName = 'download') {
  return http.get<AxiosResponse<Blob>>(url, { responseType: 'blob' }).then((res) => {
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
