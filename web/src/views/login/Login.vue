<template>
  <div class="wrap">
    <el-card class="card">
      <h2 class="title">职达·AI</h2>
      <p class="sub">模拟面试与简历筛选系统</p>
      <el-form @submit.prevent>
        <el-form-item><el-input v-model="form.username" placeholder="用户名" size="large" /></el-form-item>
        <el-form-item><el-input v-model="form.password" type="password" placeholder="密码" size="large" show-password @keyup.enter="onLogin" /></el-form-item>
        <el-button type="primary" size="large" style="width:100%" :loading="loading" @click="onLogin">登 录</el-button>
      </el-form>
      <div class="demo">演示账号（密码均为 123456）：
        <el-button size="small" @click="fill('candidate')">求职者</el-button>
        <el-button size="small" @click="fill('hr')">HR</el-button>
        <el-button size="small" @click="fill('admin')">管理员</el-button>
      </div>
      <div class="reg">没有账号？<router-link to="/register">去注册</router-link></div>
    </el-card>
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
.wrap { height: 100vh; display: flex; align-items: center; justify-content: center; background: linear-gradient(135deg, #1d2935, #34495e); }
.card { width: 400px; padding: 10px 12px; }
.title { text-align: center; margin: 8px 0 4px; }
.sub { text-align: center; color: #999; margin-bottom: 24px; font-size: 13px; }
.demo { margin-top: 18px; font-size: 13px; color: #888; display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.reg { margin-top: 12px; font-size: 13px; text-align: center; }
</style>
