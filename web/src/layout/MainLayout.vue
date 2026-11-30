<template>
  <el-container class="layout">
    <el-aside width="210px" class="aside">
      <div class="logo">职达·AI</div>
      <el-menu :default-active="$route.path" router background-color="#1d2935" text-color="#cfd8e3" active-text-color="#409eff">
        <template v-if="auth.role === 'CANDIDATE'">
          <el-menu-item index="/candidate/resumes"><el-icon><Document /></el-icon>我的简历</el-menu-item>
          <el-menu-item index="/candidate/jobs"><el-icon><Briefcase /></el-icon>职位广场</el-menu-item>
          <el-menu-item index="/candidate/applications"><el-icon><List /></el-icon>我的投递</el-menu-item>
          <el-menu-item index="/candidate/interviews"><el-icon><VideoCamera /></el-icon>AI模拟面试</el-menu-item>
        </template>
        <template v-else-if="auth.role === 'HR'">
          <el-menu-item index="/hr/positions"><el-icon><Briefcase /></el-icon>职位管理</el-menu-item>
        </template>
        <template v-else-if="auth.role === 'ADMIN'">
          <el-menu-item index="/admin/dashboard"><el-icon><DataAnalysis /></el-icon>数据大盘</el-menu-item>
          <el-menu-item index="/admin/users"><el-icon><User /></el-icon>用户管理</el-menu-item>
          <el-menu-item index="/admin/questions"><el-icon><Collection /></el-icon>题库管理</el-menu-item>
          <el-menu-item index="/admin/llm"><el-icon><Cpu /></el-icon>大模型配置</el-menu-item>
          <el-menu-item index="/admin/ai-logs"><el-icon><TrendCharts /></el-icon>AI调用日志</el-menu-item>
        </template>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <span class="sysname">职达·AI</span>
        <el-tag :type="roleTagType" effect="dark">{{ roleText }}</el-tag>
        <span class="uname">{{ auth.user?.realName || auth.user?.username }}</span>
        <el-button link type="danger" @click="auth.logout()">退出登录</el-button>
      </el-header>
      <el-main class="main"><router-view /></el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const roleText = computed(() => ({ CANDIDATE: '求职者', HR: 'HR', ADMIN: '管理员' } as any)[auth.role] || auth.role)
const roleTagType = computed(() => ({ CANDIDATE: 'success', HR: 'warning', ADMIN: 'danger' } as any)[auth.role] || 'info')
</script>

<style scoped>
.layout { height: 100vh; }
.aside { background: #1d2935; }
.logo { color: #fff; font-size: 20px; font-weight: 700; text-align: center; padding: 22px 0; letter-spacing: 2px; }
.header { display: flex; align-items: center; gap: 12px; justify-content: flex-end; border-bottom: 1px solid #eee; }
.sysname { font-size: 17px; font-weight: 700; margin-right: auto; }
.uname { color: #666; }
.main { background: #f5f7fa; }
</style>
