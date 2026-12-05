<template>
  <el-container class="layout">
    <el-aside :width="collapsed ? '64px' : '220px'" class="aside">
      <div class="logo">
        <div class="logo-mark">职</div>
        <transition name="fade"><span v-if="!collapsed" class="logo-text">职达·AI</span></transition>
      </div>
      <el-menu :default-active="$route.path" router :collapse="collapsed" :collapse-transition="false"
               background-color="transparent" text-color="#98a2b3" active-text-color="#ffffff"
               class="side-menu">
        <template v-if="auth.role === 'CANDIDATE'">
          <el-menu-item index="/candidate/resumes"><el-icon><Document /></el-icon><span>我的简历</span></el-menu-item>
          <el-menu-item index="/candidate/jobs"><el-icon><Suitcase /></el-icon><span>职位广场</span></el-menu-item>
          <el-menu-item index="/candidate/applications"><el-icon><Memo /></el-icon><span>我的投递</span></el-menu-item>
          <el-menu-item index="/candidate/interviews"><el-icon><VideoCamera /></el-icon><span>AI模拟面试</span></el-menu-item>
        </template>
        <template v-else-if="auth.role === 'HR'">
          <el-menu-item index="/hr/positions"><el-icon><Suitcase /></el-icon><span>职位管理</span></el-menu-item>
        </template>
        <template v-else-if="auth.role === 'ADMIN'">
          <el-menu-item index="/admin/dashboard"><el-icon><DataAnalysis /></el-icon><span>数据大盘</span></el-menu-item>
          <el-menu-item index="/admin/users"><el-icon><User /></el-icon><span>用户管理</span></el-menu-item>
          <el-menu-item index="/admin/questions"><el-icon><Collection /></el-icon><span>题库管理</span></el-menu-item>
          <el-menu-item index="/admin/llm"><el-icon><Cpu /></el-icon><span>大模型配置</span></el-menu-item>
          <el-menu-item index="/admin/ai-logs"><el-icon><TrendCharts /></el-icon><span>AI调用日志</span></el-menu-item>
        </template>
      </el-menu>
      <div class="aside-foot" v-if="!collapsed">
        <div class="env-chip">v1.0 · 企业内部版</div>
      </div>
    </el-aside>

    <el-container>
      <el-header class="header">
        <el-icon class="collapse-btn" @click="collapsed = !collapsed">
          <Expand v-if="collapsed" /><Fold v-else />
        </el-icon>
        <el-breadcrumb separator="/">
          <el-breadcrumb-item>职达·AI</el-breadcrumb-item>
          <el-breadcrumb-item>{{ currentTitle }}</el-breadcrumb-item>
        </el-breadcrumb>
        <div style="flex:1"></div>
        <el-dropdown @command="onCmd">
          <div class="user-chip">
            <el-avatar :size="30" class="uavatar">{{ avatarChar }}</el-avatar>
            <div class="uinfo">
              <span class="uname">{{ auth.user?.realName || auth.user?.username }}</span>
              <el-tag size="small" :type="roleType" effect="light" round>{{ roleText }}</el-tag>
            </div>
            <el-icon><ArrowDown /></el-icon>
          </div>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="logout" divided>
                <el-icon><SwitchButton /></el-icon>退出登录
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </el-header>
      <el-main class="main">
        <ErrorBoundary><router-view /></ErrorBoundary>
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute } from 'vue-router'
import ErrorBoundary from '@/components/ErrorBoundary.vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const collapsed = ref(false)

const roleText = computed(() => ({ CANDIDATE: '求职者', HR: 'HR', ADMIN: '管理员' } as any)[auth.role] || auth.role)
const roleType = computed(() => ({ CANDIDATE: 'success', HR: 'warning', ADMIN: 'danger' } as any)[auth.role] || 'info')
const avatarChar = computed(() => (auth.user?.realName || auth.user?.username || '用').slice(0, 1))
const currentTitle = computed(() => (route.meta.title as string) || '')

function onCmd(cmd: string) {
  if (cmd === 'logout') auth.logout()
}
</script>

<style scoped>
.layout { height: 100vh; }
.aside {
  background: linear-gradient(180deg, var(--zhida-sidebar) 0%, var(--zhida-sidebar-2) 100%);
  display: flex; flex-direction: column;
  transition: width .2s ease;
  overflow-x: hidden;
}
.logo { display: flex; align-items: center; gap: 10px; padding: 18px 16px 16px; }
.logo-mark {
  width: 36px; height: 36px; border-radius: 10px; flex-shrink: 0;
  background: linear-gradient(135deg, #3b82f6, #2563eb);
  color: #fff; font-weight: 800; font-size: 17px;
  display: flex; align-items: center; justify-content: center;
  box-shadow: 0 2px 8px rgba(37, 99, 235, .45);
}
.logo-text { color: #fff; font-size: 17px; font-weight: 700; letter-spacing: 1px; white-space: nowrap; }
.side-menu { border-right: none; flex: 1; }
.side-menu .el-menu-item { margin: 4px 10px; border-radius: 8px; height: 44px; }
.side-menu .el-menu-item:hover { background: rgba(255,255,255,.06); }
.side-menu .el-menu-item.is-active {
  background: linear-gradient(90deg, #2563eb, #3b82f6);
  box-shadow: 0 2px 8px rgba(37, 99, 235, .4);
}
.aside-foot { padding: 14px; }
.env-chip { color: #667085; font-size: 11px; text-align: center; border: 1px dashed #334155; border-radius: 6px; padding: 5px; }
.header {
  display: flex; align-items: center; gap: 14px;
  background: #fff; border-bottom: 1px solid var(--zhida-border);
  height: 58px;
}
.collapse-btn { font-size: 18px; color: var(--zhida-text-2); cursor: pointer; }
.collapse-btn:hover { color: var(--zhida-primary); }
.user-chip { display: flex; align-items: center; gap: 9px; cursor: pointer; padding: 4px 8px; border-radius: 8px; }
.user-chip:hover { background: var(--zhida-bg); }
.uavatar { background: linear-gradient(135deg, #3b82f6, #1d4ed8); font-weight: 600; }
.uinfo { display: flex; align-items: center; gap: 7px; }
.uname { font-size: 14px; color: var(--zhida-text); font-weight: 500; }
.main { background: var(--zhida-bg); padding: 20px 24px; overflow-y: auto; }
.fade-enter-active, .fade-leave-active { transition: opacity .15s; }
.fade-enter-from, .fade-leave-to { opacity: 0; }
</style>
