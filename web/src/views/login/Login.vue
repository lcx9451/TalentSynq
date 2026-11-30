<template>
  <div class="auth-wrap">
    <div class="brand-pane">
      <div class="brand-body">
        <div class="brand-logo"><span class="mark">职</span>职达·AI</div>
        <h1>AI 驱动的招聘<br/>与求职效率平台</h1>
        <p class="sub">简历智能优化评分 · AI 视频模拟面试 · 硬条件自动筛选 · 深度评估报告</p>
        <ul class="points">
          <li><el-icon><CircleCheck /></el-icon>简历一键优化，AI 逐条改写建议并支持版本回退</li>
          <li><el-icon><CircleCheck /></el-icon>视频模拟面试，真实追问与多维度评估报告</li>
          <li><el-icon><CircleCheck /></el-icon>职位硬性条件秒级过滤，AI 深度评语辅助决策</li>
        </ul>
      </div>
      <div class="brand-foot">© 2026 职达·AI · 企业内部版 v1.0</div>
    </div>
    <div class="form-pane">
      <el-card class="card" shadow="never">
        <h2 class="title">欢迎登录</h2>
        <p class="sub2">登录后进入你的工作台</p>
        <el-form @submit.prevent>
          <el-form-item>
            <el-input v-model="form.username" placeholder="用户名" size="large">
              <template #prefix><el-icon><User /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-form-item>
            <el-input v-model="form.password" type="password" placeholder="密码" size="large" show-password @keyup.enter="onLogin">
              <template #prefix><el-icon><Lock /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-button type="primary" size="large" class="login-btn" :loading="loading" @click="onLogin">登 录</el-button>
        </el-form>
        <el-divider class="demo-div">演示账号（密码 123456）</el-divider>
        <div class="demo-row">
          <el-button plain @click="fill('candidate')"><el-icon><User /></el-icon>求职者</el-button>
          <el-button plain @click="fill('hr')"><el-icon><Briefcase /></el-icon>HR</el-button>
          <el-button plain @click="fill('admin')"><el-icon><Setting /></el-icon>管理员</el-button>
        </div>
        <div class="reg">还没有账号？<router-link to="/register">立即注册</router-link></div>
      </el-card>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore, homeOf } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()
const form = reactive({ username: '', password: '' })
const loading = ref(false)

function fill(u: string) { form.username = u; form.password = '123456' }

async function onLogin() {
  if (!form.username || !form.password) return ElMessage.warning('请输入用户名和密码')
  loading.value = true
  try {
    const user = await auth.login(form)
    ElMessage.success('登录成功')
    router.push(homeOf(user.role))
  } finally { loading.value = false }
}
</script>

<style scoped>
.auth-wrap { min-height: 100vh; display: flex; }
.brand-pane {
  flex: 1.2; color: #fff; padding: 56px 60px;
  display: flex; flex-direction: column; justify-content: space-between;
  background: linear-gradient(135deg, #101828 0%, #1b2537 55%, #1d4ed8 130%);
  position: relative; overflow: hidden;
}
.brand-pane::after {
  content: ''; position: absolute; width: 520px; height: 520px; border-radius: 50%;
  background: radial-gradient(circle, rgba(59,130,246,.25), transparent 65%);
  right: -140px; bottom: -140px;
}
.brand-logo { display: flex; align-items: center; gap: 10px; font-size: 20px; font-weight: 700; letter-spacing: 1px; }
.brand-logo .mark {
  width: 40px; height: 40px; border-radius: 11px;
  background: linear-gradient(135deg, #3b82f6, #2563eb);
  display: flex; align-items: center; justify-content: center; font-size: 19px;
  box-shadow: 0 4px 14px rgba(37, 99, 235, .5);
}
.brand-pane h1 { font-size: 38px; line-height: 1.35; margin: 60px 0 14px; letter-spacing: -.5px; }
.brand-pane .sub { color: #98a2b3; font-size: 15px; margin-bottom: 34px; }
.points { list-style: none; padding: 0; margin: 0; }
.points li { display: flex; align-items: center; gap: 10px; color: #d0d5dd; font-size: 14px; margin-bottom: 14px; }
.points .el-icon { color: #60a5fa; font-size: 17px; }
.brand-foot { color: #667085; font-size: 12px; }
.form-pane { flex: 1; display: flex; align-items: center; justify-content: center; background: var(--zhida-bg); padding: 30px; }
.card { width: 400px; border-radius: 16px; border: 1px solid var(--zhida-border); box-shadow: var(--zhida-shadow-hover); }
.title { text-align: center; margin: 6px 0 4px; font-size: 22px; }
.sub2 { text-align: center; color: var(--zhida-text-3); margin: 0 0 22px; font-size: 13px; }
.login-btn { width: 100%; margin-top: 4px; letter-spacing: 6px; }
.demo-div { margin: 22px 0 14px; }
.demo-div :deep(.el-divider__text) { font-size: 12px; color: var(--zhida-text-3); }
.demo-row { display: flex; gap: 10px; }
.demo-row .el-button { flex: 1; }
.reg { margin-top: 18px; font-size: 13px; text-align: center; color: var(--zhida-text-2); }
.reg a { color: var(--zhida-primary); text-decoration: none; }
@media (max-width: 900px) { .brand-pane { display: none; } }
</style>
