<template>
  <el-row :gutter="16" v-loading="loading">
    <el-col :span="12">
      <el-card>
        <div class="sechead"><h4>AI 优化建议</h4><el-button type="primary" :loading="optimizing" @click="optimize">生成优化建议</el-button></div>
        <el-empty v-if="!suggestions.length" description="点击右上按钮，AI 将逐条给出改写建议" />
        <div v-for="(s, i) in suggestions" :key="i" class="sug">
          <el-tag size="small">{{ moduleText(s.module) }}</el-tag>
          <p class="orig">原：{{ s.original }}</p>
          <p class="opt">改：{{ s.optimized }}</p>
          <p class="reason">💡 {{ s.reason }}</p>
          <el-button size="small" type="success" @click="apply(s)">采纳（自动备份快照）</el-button>
        </div>
        <template v-if="snapshots.length">
          <h4 style="margin-top:18px">版本快照</h4>
          <div v-for="s in snapshots" :key="s.id" class="snap">
            <span>{{ s.createTime }}</span><span class="reason">{{ s.reason }}</span>
            <el-button link type="primary" @click="restore(s)">恢复到此版本</el-button>
          </div>
        </template>
      </el-card>
    </el-col>
    <el-col :span="12">
      <el-card>
        <div class="sechead"><h4>AI 评分</h4><el-button type="primary" :loading="scoring" @click="score">开始评分</el-button></div>
        <el-empty v-if="!scoreResult" description="点击右上按钮，AI 将从五个维度为简历打分" />
        <template v-else>
          <div class="score-top">
            <el-progress type="circle" :percentage="scoreResult.total || 0" :width="130" :color="scoreColor" />
            <div class="score-label">综合得分</div>
          </div>
          <div v-for="d in scoreResult.dimensions" :key="d.name" class="dim">
            <div class="dimline"><span>{{ d.name }}</span><b>{{ d.score }}</b></div>
            <el-progress :percentage="d.score" :stroke-width="8" />
            <p class="reason">{{ d.comment }}</p>
          </div>
          <template v-if="scoreResult.problems?.length">
            <h4>问题清单</h4>
            <el-alert v-for="(p, i) in scoreResult.problems" :key="i" :title="p" type="warning" :closable="false" style="margin-bottom:6px" />
          </template>
          <template v-if="scoreResult.suggestions?.length">
            <h4>改进建议</h4>
            <ol><li v-for="(s, i) in scoreResult.suggestions" :key="i">{{ s }}</li></ol>
          </template>
        </template>
      </el-card>
    </el-col>
  </el-row>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { optimizeResume, applySuggestion, listSnapshots, restoreSnapshot, scoreResume } from '@/api/resume'

const route = useRoute()
const id = route.params.id as string
const loading = ref(false)
const suggestions = ref<any[]>([])
const snapshots = ref<any[]>([])
const scoreResult = ref<any>(null)
const optimizing = ref(false)
const scoring = ref(false)
const moduleText = (m: string) => ({ summary: '个人优势', work: '工作经历', project: '项目经历', edu: '教育经历' } as any)[m] || m
const scoreColor = '#409eff'

async function optimize() {
  optimizing.value = true
  try { suggestions.value = (await optimizeResume(id))?.suggestions || []; if (!suggestions.value.length) ElMessage.info('AI 认为当前简历已比较完善') }
  finally { optimizing.value = false }
}

async function apply(s: any) {
  await ElMessageBox.confirm('采纳后原文将被替换，并自动生成版本快照（可恢复）。确认？', '采纳建议', { type: 'info' })
  await applySuggestion(id, { module: s.module, original: s.original, optimized: s.optimized })
  ElMessage.success('已采纳，已生成快照')
  loadSnapshots()
}

async function restore(s: any) {
  await ElMessageBox.confirm('恢复到该版本？当前状态会先自动备份。', '恢复快照', { type: 'warning' })
  await restoreSnapshot(s.id)
  ElMessage.success('已恢复')
  loadSnapshots()
}

async function score() {
  scoring.value = true
  try { scoreResult.value = await scoreResume(id) } finally { scoring.value = false }
}

async function loadSnapshots() {
  snapshots.value = (await listSnapshots(id)) || []
}

onMounted(async () => { loading.value = true; try { await loadSnapshots() } finally { loading.value = false } })
</script>

<style scoped>
.sechead { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.sug { border: 1px solid #eee; border-radius: 8px; padding: 10px; margin-bottom: 10px; }
.orig { color: #999; text-decoration: line-through; font-size: 13px; margin: 6px 0 2px; }
.opt { color: #2e7d32; font-size: 13px; font-weight: 600; margin: 2px 0; }
.reason { color: #aaa; font-size: 12px; margin: 2px 0 8px; }
.snap { display: flex; align-items: center; gap: 10px; font-size: 13px; padding: 4px 0; }
.score-top { text-align: center; margin: 10px 0; }
.score-label { color: #888; margin-top: 6px; }
.dim { margin-bottom: 12px; }
.dimline { display: flex; justify-content: space-between; font-size: 13px; }
</style>
