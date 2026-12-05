<template>
  <div v-loading="loading" class="report">
    <el-card v-if="report">
      <div class="top">
        <el-progress type="circle" :percentage="report.totalScore || 0" :width="150" />
        <div class="tlabel">综合评分</div>
        <div style="margin-left:30px; display:inline-flex; gap:10px">
          <el-button @click="$router.push('/candidate/interviews/' + id + '/answers')">
            <el-icon><Memo /></el-icon>&nbsp;逐题答题报告
          </el-button>
          <el-button type="primary" @click="downloadReport(id)">导出报告 PDF</el-button>
        </div>
      </div>
      <div v-for="d in (report.dimensions || report.dims || [])" :key="d.name" class="dim">
        <div class="dimline"><span>{{ d.name }}</span><b>{{ d.score }}</b></div>
        <el-progress :percentage="d.score" :stroke-width="8" />
        <p class="comment">{{ d.comment }}</p>
      </div>
      <el-alert type="success" :closable="false" title="亮点" :description="report.strengths" style="margin-top:14px" />
      <el-alert type="warning" :closable="false" title="不足" :description="report.weaknesses" style="margin-top:10px" />
      <el-alert type="info" :closable="false" title="改进建议" :description="report.suggestions" style="margin-top:10px" />
    </el-card>
    <el-card v-else>
      <el-empty description="评估报告生成中，AI 正在分析你的整场面试表现…">
        <el-button type="primary" :loading="retrying" @click="retry">刷新</el-button>
      </el-empty>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { getSession, downloadReport } from '@/api/interview'
import { pollTask } from '@/api/common'

const route = useRoute()
const id = route.params.id as string
const loading = ref(true)
const retrying = ref(false)
const report = ref<any>(null)
let reportTimer: any = null

async function load() {
  const detail: any = await getSession(id)
  report.value = detail.report || null
}

async function retry() {
  retrying.value = true
  try { await load() } finally { retrying.value = false }
}

// 报告未生成时后台轮询详情，最多约 60 秒
function pollReport() {
  let attempts = 0
  reportTimer = setInterval(async () => {
    attempts++
    if (attempts > 15) { clearInterval(reportTimer); return }
    try {
      await load()
      if (report.value) clearInterval(reportTimer)
    } catch { clearInterval(reportTimer) }
  }, 4000)
}

onMounted(async () => {
  try {
    const taskId = route.query.taskId
    if (taskId) {
      try { await pollTask(String(taskId), 2000) } catch {}
    }
    await load()
    if (!report.value) pollReport()
  } finally { loading.value = false }
})

onUnmounted(() => clearInterval(reportTimer))
</script>

<style scoped>
.report { max-width: 900px; margin: 0 auto; }
.top { text-align: center; padding: 10px 0 20px; }
.tlabel { color: #888; margin-top: 8px; }
.dim { margin: 14px 0; }
.dimline { display: flex; justify-content: space-between; font-size: 13px; }
.comment { color: #999; font-size: 12px; margin: 4px 0 0; }
</style>
