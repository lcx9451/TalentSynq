<template>
  <div class="wrap">
    <el-card class="card">
      <h2 class="title">注册账号</h2>
      <el-form label-width="80px">
        <el-form-item label="角色"><el-radio-group v-model="form.role">
          <el-radio value="CANDIDATE">求职者</el-radio>
          <el-radio value="HR">招聘者(HR)</el-radio>
        </el-radio-group></el-form-item>
        <el-form-item label="用户名"><el-input v-model="form.username" /></el-form-item>
        <el-form-item label="密码"><el-input v-model="form.password" type="password" show-password /></el-form-item>
        <el-form-item label="确认密码"><el-input v-model="confirm" type="password" show-password /></el-form-item>
        <el-form-item label="真实姓名"><el-input v-model="form.realName" /></el-form-item>
        <el-form-item label="手机号"><el-input v-model="form.phone" /></el-form-item>
        <el-form-item label="邮箱"><el-input v-model="form.email" /></el-form-item>
        <el-button type="primary" style="width:100%" :loading="loading" @click="onRegister">注 册</el-button>
      </el-form>
      <div class="back"><router-link to="/login">已有账号？去登录</router-link></div>
    </el-card>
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
.wrap { height: 100vh; display: flex; align-items: center; justify-content: center; background: linear-gradient(135deg, #1d2935, #34495e); }
.card { width: 460px; }
.title { text-align: center; }
.back { margin-top: 12px; font-size: 13px; text-align: center; }
</style>
