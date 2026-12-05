<template>
  <div v-if="error" class="eb">
    <el-result icon="error" title="这个页面出错了" :sub-title="hint">
      <template #extra>
        <el-button type="primary" @click="reload">重新加载页面</el-button>
        <el-button @click="goHome">返回首页</el-button>
      </template>
    </el-result>
    <pre v-if="detail" class="eb-detail">{{ detail }}</pre>
  </div>
  <slot v-else />
</template>

<script setup lang="ts">
import { computed, onErrorCaptured, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

/**
 * 页面级错误边界：任何子组件渲染抛错时，只把这一块换成兜底页，
 * 而不是整页白屏（白屏是最差的一种"报错"，用户连"哪里错了"都不知道）。
 * 路由切换自动复位，避免一次报错把整个应用焊死在兜底页。
 */
const error = ref<Error | null>(null)
const route = useRoute()
const router = useRouter()

onErrorCaptured((err) => {
  error.value = err as Error
  console.error('[ErrorBoundary]', err)
  // 返回 false 阻止继续向上冒泡，交给这里兜住
  return false
})

watch(() => route.fullPath, () => { error.value = null })

const hint = computed(() => '页面渲染时遇到了未预期的错误，可能是数据格式异常。可以重新加载试试。')
const detail = computed(() => (error.value ? String(error.value.message || error.value) : ''))

function reload() {
  error.value = null
  router.go(0)
}

function goHome() {
  error.value = null
  router.push('/')
}
</script>

<style scoped>
.eb { background: #fff; border-radius: var(--zhida-radius); padding: 24px 0 32px; }
.eb-detail {
  max-width: 720px; margin: 0 auto; padding: 12px 14px;
  background: #f8f9fb; border: 1px solid var(--zhida-border); border-radius: 8px;
  color: var(--zhida-text-3); font-size: 12px; white-space: pre-wrap; word-break: break-all;
}
</style>
