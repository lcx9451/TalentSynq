<template>
  <div class="auth-wrap">
    <div class="form-pane full">
      <el-card class="card" shadow="never">
        <h2 class="title">注册职达·AI 账号</h2>
        <p class="sub2">加入平台，开启高效求职或招聘</p>
        <el-form label-width="90px" label-position="top">
          <el-form-item label="选择角色">
            <el-radio-group v-model="form.role" class="role-group">
              <el-radio-button value="CANDIDATE">求职者</el-radio-button>
              <el-radio-button value="HR">招聘者 (HR)</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="用户名"><el-input v-model="form.username" placeholder="3-32位字符" /></el-form-item>
          <el-row :gutter="12">
            <el-col :span="12"><el-form-item label="密码"><el-input v-model="form.password" type="password" show-password placeholder="至少6位" /></el-form-item></el-col>
            <el-col :span="12"><el-form-item label="确认密码"><el-input v-model="confirm" type="password" show-password /></el-form-item></el-col>
          </el-row>
          <el-form-item label="真实姓名"><el-input v-model="form.realName" /></el-form-item>
          <el-row :gutter="12">
            <el-col :span="12"><el-form-item label="手机号"><el-input v-model="form.phone" /></el-form-item></el-col>
            <el-col :span="12"><el-form-item label="邮箱"><el-input v-model="form.email" /></el-form-item></el-col>
          </el-row>
          <el-button type="primary" size="large" class="reg-btn" :loading="loading" @click="onRegister">注 册</el-button>
        </el-form>
        <div class="back"><router-link to="/login">已有账号？返回登录</router-link></div>
      </el-card>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { register } from '@/api/auth'

const router = useRouter()
const form = reactive({ username: '', password: '', role: 'CANDIDATE', realName: '', phone: '', email: '' })
const confirm = ref('')
const loading = ref(false)

async function onRegister() {
  if (!form.username || form.username.length < 3) return ElMessage.warning('用户名至少3位')
  if (form.password.length < 6) return ElMessage.warning('密码至少6位')
  if (form.password !== confirm.value) return ElMessage.warning('两次密码不一致')
  loading.value = true
  try {
    await register(form)
    ElMessage.success('注册成功，请登录')
    router.push('/login')
  } finally { loading.value = false }
}
</script>

<style scoped>
.auth-wrap { min-height: 100vh; display: flex; }
.form-pane { flex: 1; display: flex; align-items: center; justify-content: center; background: linear-gradient(160deg, #f4f6fa, #e8eef7); padding: 30px; }
.form-pane.full { background: linear-gradient(160deg, #101828, #1d4ed8 200%); }
.card { width: 480px; border-radius: 16px; box-shadow: var(--zhida-shadow-hover); }
.title { text-align: center; margin: 4px 0 2px; font-size: 22px; }
.sub2 { text-align: center; color: var(--zhida-text-3); margin: 0 0 18px; font-size: 13px; }
.role-group { width: 100%; display: flex; }
.role-group :deep(.el-radio-button) { flex: 1; }
.role-group :deep(.el-radio-button__inner) { width: 100%; }
.reg-btn { width: 100%; margin-top: 8px; letter-spacing: 6px; }
.back { margin-top: 16px; font-size: 13px; text-align: center; }
.back a { color: var(--zhida-primary); text-decoration: none; }
</style>
