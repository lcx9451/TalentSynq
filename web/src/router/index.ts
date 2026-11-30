import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore, homeOf } from '@/stores/auth'
import MainLayout from '@/layout/MainLayout.vue'
import Login from '@/views/login/Login.vue'
import Register from '@/views/register/Register.vue'
import ResumeList from '@/views/candidate/ResumeList.vue'
import ResumeEditor from '@/views/candidate/ResumeEditor.vue'
import ResumeAi from '@/views/candidate/ResumeAi.vue'
import Jobs from '@/views/candidate/Jobs.vue'
import Applications from '@/views/candidate/Applications.vue'
import InterviewList from '@/views/candidate/InterviewList.vue'
import InterviewRoom from '@/views/candidate/InterviewRoom.vue'
import InterviewReport from '@/views/candidate/InterviewReport.vue'
import InterviewAnswers from '@/views/candidate/InterviewAnswers.vue'
import Positions from '@/views/hr/Positions.vue'
import Pipeline from '@/views/hr/Pipeline.vue'
import Dashboard from '@/views/admin/Dashboard.vue'
import Users from '@/views/admin/Users.vue'
import Questions from '@/views/admin/Questions.vue'
import LlmConfig from '@/views/admin/LlmConfig.vue'
import AiLogs from '@/views/admin/AiLogs.vue'
import Settings from '@/views/admin/Settings.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', component: Login },
    { path: '/register', component: Register },
    {
      path: '/',
      component: MainLayout,
      children: [
        { path: '', redirect: () => homeOf(useAuthStore().role) },
        { path: 'candidate/resumes', component: ResumeList, meta: { role: 'CANDIDATE', title: '我的简历' } },
        { path: 'candidate/resumes/:id/editor', component: ResumeEditor, meta: { role: 'CANDIDATE', title: '简历编辑' } },
        { path: 'candidate/resumes/:id/ai', component: ResumeAi, meta: { role: 'CANDIDATE', title: 'AI助手' } },
        { path: 'candidate/jobs', component: Jobs, meta: { role: 'CANDIDATE', title: '职位广场' } },
        { path: 'candidate/applications', component: Applications, meta: { role: 'CANDIDATE', title: '我的投递' } },
        { path: 'candidate/interviews', component: InterviewList, meta: { role: 'CANDIDATE', title: 'AI模拟面试' } },
        { path: 'candidate/interviews/:id/room', component: InterviewRoom, meta: { role: 'CANDIDATE', title: '面试间' } },
        { path: 'candidate/interviews/:id/report', component: InterviewReport, meta: { role: 'CANDIDATE', title: '面试报告' } },
        { path: 'candidate/interviews/:id/answers', component: InterviewAnswers, meta: { role: 'CANDIDATE', title: '答题报告' } },
        { path: 'hr/positions', component: Positions, meta: { role: 'HR', title: '职位管理' } },
        { path: 'hr/positions/:id/pipeline', component: Pipeline, meta: { role: 'HR', title: '筛选池' } },
        { path: 'admin/dashboard', component: Dashboard, meta: { role: 'ADMIN', title: '数据大盘' } },
        { path: 'admin/users', component: Users, meta: { role: 'ADMIN', title: '用户管理' } },
        { path: 'admin/questions', component: Questions, meta: { role: 'ADMIN', title: '题库管理' } },
        { path: 'admin/llm', component: LlmConfig, meta: { role: 'ADMIN', title: '大模型配置' } },
        { path: 'admin/ai-logs', component: AiLogs, meta: { role: 'ADMIN', title: 'AI调用日志' } },
        { path: 'admin/settings', component: Settings, meta: { role: 'ADMIN', title: '系统设置' } }
      ]
    },
    { path: '/:pathMatch(.*)*', redirect: '/' }
  ]
})

// 全局前置守卫：无 token 去登录；已登录访问登录/注册页按角色回首页；角色不匹配回角色首页
router.beforeEach((to) => {
  const auth = useAuthStore()
  if (!auth.isLoggedIn) {
    return to.path === '/login' || to.path === '/register' ? true : '/login'
  }
  if (to.path === '/login' || to.path === '/register') return homeOf(auth.role)
  if (to.meta.role && to.meta.role !== auth.role) {
    if (!auth.role) { auth.logout(); return '/login' }
    return homeOf(auth.role)
  }
  return true
})

export default router
