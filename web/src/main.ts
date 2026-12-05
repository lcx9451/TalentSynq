import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import './styles/index.css'
import * as Icons from '@element-plus/icons-vue'
import App from './App.vue'
import router from './router'
import { ElMessage } from 'element-plus'

const app = createApp(App)
for (const [name, comp] of Object.entries(Icons)) app.component(name, comp as any)

/**
 * 兜底：组件渲染/生命周期里没被 ErrorBoundary 捕获的异常（例如事件回调里抛的），
 * 至少让用户看到一句人话，而不是静默失败或只在控制台留一行红字。
 */
app.config.errorHandler = (err, _instance, info) => {
  console.error('[global error]', info, err)
  ElMessage.error('操作出错了，请稍后重试（' + info + '）')
}

window.addEventListener('unhandledrejection', (e) => {
  // 被 axios 拦截器处理过的业务错误不用再弹一次
  const msg = (e.reason && (e.reason.message || e.reason.msg)) || ''
  if (msg.includes('timeout')) ElMessage.error('请求超时，请检查网络后重试')
})

app.use(createPinia()).use(router).use(ElementPlus, { locale: zhCn })
app.mount('#app')
