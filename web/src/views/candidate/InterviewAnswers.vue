<template>
  <div class="page" v-loading="loading">
    <div class="page-header">
      <div>
        <div class="ph-title">面试答题报告</div>
        <div class="ph-desc">{{ session?.direction || '通用面试' }} · {{ session?.createTime }} · 共 {{ qas.length }} 问</div>
      </div>
      <div class="ph-actions">
        <el-button v-if="report" type="primary" plain @click="$router.push('/candidate/interviews/' + id + '/report')">
          <el-icon><DataAnalysis /></el-icon>&nbsp;查看综合评估报告
        </el-button>
        <el-button @click="exportTxt"><el-icon><Download /></el-icon>&nbsp;导出答题记录</el-button>
      </div>
    </div>

    <el-alert v-if="!qas.length && !loading" title="该面试没有答题记录" type="info" :closable="false" />

    <div v-for="qa in qas" :key="qa.seq" class="qa-card">
      <div class="qa-q">
        <div class="qa-badge">{{ qa.seq }}</div>
        <div class="qa-qbody">
          <div class="qa-meta">
            <el-tag size="small" effect="plain" :type="qa.questionSource === 'BANK' ? 'primary' : 'warning'">
              {{ qa.questionSource === 'BANK' ? '经典题库' : 'AI 追问' }}
            </el-tag>
            <span v-if="qa.durationSec != null" class="qa-dur">答题用时 {{ fmtDur(qa.durationSec) }}</span>
          </div>
          <p class="qa-qtext">{{ qa.question }}</p>
        </div>
      </div>

      <div class="qa-block my">
        <div class="qa-block-head"><span class="dot my-dot"></span>我的回答</div>
        <p class="qa-text" :class="{ empty: !qa.answerText }">{{ qa.answerText || '（未作答 / 中途放弃）' }}</p>
      </div>

      <div class="qa-block ai" v-if="qa.aiFeedback">
        <div class="qa-block-head"><span class="dot ai-dot"></span>AI 点评</div>
        <p class="qa-text ai-text">{{ qa.aiFeedback }}</p>
      </div>
      <div class="qa-block ai none" v-else>
        <div class="qa-block-head"><span class="dot ai-dot"></span>AI 点评</div>
        <p class="qa-text empty">（该题无点评：面试在此题前结束或 AI 调用未完成）</p>
      </div>

      <div class="qa-block ref" v-if="qa.answerPoints">
        <div class="qa-block-head"><span class="dot ref-dot"></span>标准答案要点</div>
        <p class="qa-text ref-text">{{ qa.answerPoints }}</p>
      </div>
      <div class="qa-block ref" v-else>
        <div class="qa-block-head">
          <span class="dot ref-dot"></span>标准答案要点
          <el-button
            size="small" text type="primary" :loading="pointsLoading[qa.seq]"
            @click="loadPoints(qa)">AI 生成要点</el-button>
        </div>
        <p class="qa-text empty">（按需生成：只有点开才调模型，正常答题过程不消耗这部分 token）</p>
      </div>
    </div>

    <div class="foot-actions" v-if="qas.length">
      <el-button type="primary" @click="$router.push('/candidate/interviews')"><el-icon><Back /></el-icon>&nbsp;返回面试列表</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, reactive } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getSession, getAnswerPoints } from '@/api/interview'

const route = useRoute()
const id = route.params.id as string
const loading = ref(true)
const session = ref<any>(null)
const qas = ref<any[]>([])
const report = ref<any>(null)
const pointsLoading = reactive<Record<number, boolean>>({})

async function loadPoints(qa: any) {
  pointsLoading[qa.seq] = true
  try {
    const res: any = await getAnswerPoints(id, qa.seq)
    qa.answerPoints = typeof res === 'string' ? res : res?.data
    if (!qa.answerPoints) ElMessage.warning('暂未生成要点，请稍后重试')
  } catch (e: any) {
    ElMessage.error(e?.msg || e?.message || '生成失败')
  } finally {
    pointsLoading[qa.seq] = false
  }
}

function fmtDur(s: number) {
  if (!s) return '-'
  const m = Math.floor(s / 60)
  return m > 0 ? m + ' 分 ' + (s % 60) + ' 秒' : s + ' 秒'
}

function exportTxt() {
  const lines: string[] = [
    '职达·AI 面试答题报告',
    '方向: ' + (session.value?.direction || '通用面试'),
    '时间: ' + session.value?.createTime,
    '题数: ' + qas.value.length,
    ''.padEnd(40, '=')
  ]
  for (const qa of qas.value) {
    lines.push('', '【第 ' + qa.seq + ' 问·' + (qa.questionSource === 'BANK' ? '题库' : 'AI追问') + '】' + qa.question)
    lines.push('【我的回答】' + (qa.answerText || '(未作答)'))
    if (qa.aiFeedback) lines.push('【AI 点评】' + qa.aiFeedback)
    if (qa.answerPoints) lines.push('【标准答案要点】' + qa.answerPoints)
    if (qa.durationSec != null) lines.push('【用时】' + fmtDur(qa.durationSec))
    lines.push(''.padEnd(40, '-'))
  }
  const blob = new Blob([lines.join('\n')], { type: 'text/plain;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = '面试答题报告-' + (session.value?.direction || '通用') + '.txt'
  a.click()
  URL.revokeObjectURL(a.href)
}

onMounted(async () => {
  try {
    const d: any = await getSession(id)
    session.value = d.session || d
    qas.value = (d.qas || d.qaList || []).slice().sort((x: any, y: any) => x.seq - y.seq)
    report.value = d.report || null
  } finally { loading.value = false }
})
</script>

<style scoped>
.qa-card {
  background: #fff; border: 1px solid var(--zhida-border); border-radius: var(--zhida-radius);
  padding: 18px 20px; margin-bottom: 16px; box-shadow: var(--zhida-shadow);
}
.qa-q { display: flex; gap: 13px; margin-bottom: 14px; }
.qa-badge {
  width: 40px; height: 40px; border-radius: 11px; flex-shrink: 0;
  background: linear-gradient(135deg, #3b82f6, #1d4ed8); color: #fff;
  font-size: 18px; font-weight: 800;
  display: flex; align-items: center; justify-content: center;
}
.qa-meta { display: flex; align-items: center; gap: 10px; margin-bottom: 6px; }
.qa-dur { color: var(--zhida-text-3); font-size: 12px; }
.qa-qtext { font-size: 16px; font-weight: 600; line-height: 1.6; margin: 0; color: var(--zhida-text); }
.qa-block { border-radius: 10px; padding: 12px 15px; margin-bottom: 10px; }
.qa-block.my { background: #f8fafc; border: 1px solid var(--zhida-border); }
.qa-block.ai { background: #eff6ff; border: 1px solid #dbeafe; }
.qa-block.ref { background: #f0fdf4; border: 1px solid #bbf7d0; }
.ref-dot { background: #16a34a; }
.ref-text { color: #166534; }
.qa-block.ai.none { background: var(--zhida-bg); }
.qa-block-head { display: flex; align-items: center; gap: 7px; font-size: 13px; font-weight: 600; color: var(--zhida-text-2); margin-bottom: 6px; }
.dot { width: 8px; height: 8px; border-radius: 50%; }
.my-dot { background: #16a34a; }
.ai-dot { background: var(--zhida-primary); }
.qa-text { margin: 0; font-size: 14px; line-height: 1.75; color: var(--zhida-text-2); white-space: pre-wrap; }
.qa-text.ai-text { color: #1e40af; }
.qa-text.empty { color: var(--zhida-text-3); font-style: italic; }
.foot-actions { display: flex; justify-content: center; margin-top: 8px; }
</style>
