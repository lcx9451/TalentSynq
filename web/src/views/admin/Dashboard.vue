<template>
  <div v-loading="loading">
    <div class="page">
    <div class="page-header">
      <div><div class="ph-title">数据大盘</div><div class="ph-desc">平台运营关键指标总览</div></div>
    </div>
    <el-row :gutter="16">
      <el-col :span="6" v-for="card in cards" :key="card.key" style="margin-bottom:16px">
        <el-card shadow="never">
          <div class="stat-card">
            <div class="stat-icon" :style="{ background: card.bg, color: card.color }"><el-icon><component :is="card.icon" /></el-icon></div>
            <div><div class="stat-num">{{ overview[card.key] ?? '-' }}</div><div class="stat-label">{{ card.label }}</div></div>
          </div>
        </el-card>
      </el-col>
    </el-row>
    <el-row :gutter="16">
      <el-col :span="12"><el-card><div ref="trendRef" style="height:340px" /></el-card></el-col>
      <el-col :span="12"><el-card><div ref="pieRef" style="height:340px" /></el-card></el-col>
    </el-row>
    <el-row :gutter="16" style="margin-top:16px">
      <el-col :span="12"><el-card><div ref="dimsRef" style="height:320px" /></el-card></el-col>
      <el-col :span="12"><el-card><div ref="degreeRef" style="height:320px" /></el-card></el-col>
    </el-row>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import * as echarts from 'echarts'
import { statsOverview, statsInterviewTrend, statsApplicationStatus, statsInterviewDims, statsTalentFacets } from '@/api/admin'

const loading = ref(false)
const overview = ref<any>({})
const cards = [
  { key: 'users', label: '用户总数', icon: 'User', bg: '#eff6ff', color: '#2563eb' },
  { key: 'candidates', label: '求职者', icon: 'Avatar', bg: '#f0fdf4', color: '#16a34a' },
  { key: 'hrs', label: 'HR', icon: 'Suitcase', bg: '#fffbeb', color: '#d97706' },
  { key: 'resumes', label: '简历数', icon: 'Document', bg: '#fef2f2', color: '#dc2626' },
  { key: 'positions', label: '在招职位', icon: 'Briefcase', bg: '#f5f3ff', color: '#7c3aed' },
  { key: 'applications', label: '投递总数', icon: 'Memo', bg: '#ecfeff', color: '#0891b2' },
  { key: 'interviews', label: '面试场次', icon: 'VideoCamera', bg: '#fff7ed', color: '#ea580c' },
  { key: 'aiCalls', label: 'AI调用次数', icon: 'MagicStick', bg: '#fdf4ff', color: '#a21caf' }
]
const trendRef = ref<HTMLDivElement>()
const pieRef = ref<HTMLDivElement>()
const dimsRef = ref<HTMLDivElement>()
const degreeRef = ref<HTMLDivElement>()
let trendChart: echarts.ECharts | null = null
let pieChart: echarts.ECharts | null = null
let dimsChart: echarts.ECharts | null = null
let degreeChart: echarts.ECharts | null = null
const statusText: any = { WAIT: '筛选中', PASS: '通过', REJECT: '淘汰', INTERVIEW: '约面' }

function onResize() {
  trendChart?.resize(); pieChart?.resize(); dimsChart?.resize(); degreeChart?.resize()
}

onMounted(async () => {
  loading.value = true
  try {
    overview.value = await statsOverview()
    const trend: any[] = await statsInterviewTrend()
    if (trendRef.value) {
      trendChart = echarts.init(trendRef.value)
      trendChart.setOption({
        title: { text: '近7日面试场次', left: 'center', textStyle: { fontSize: 14 } },
        tooltip: { trigger: 'axis' },
        xAxis: { type: 'category', data: trend.map(r => String(r.day).slice(5)) },
        yAxis: { type: 'value', minInterval: 1 },
        series: [{ type: 'line', data: trend.map(r => r.cnt), smooth: true, areaStyle: {} }]
      })
    }
    const dist: any[] = await statsApplicationStatus()
    if (pieRef.value) {
      pieChart = echarts.init(pieRef.value)
      pieChart.setOption({
        title: { text: '投递状态分布', left: 'center', textStyle: { fontSize: 14 } },
        tooltip: { trigger: 'item' },
        legend: { bottom: 0 },
        series: [{
          type: 'pie', radius: ['35%', '62%'],
          data: dist.map(r => ({ name: statusText[r.status] || r.status, value: r.cnt }))
        }]
      })
    }
    // 各维度平均分：数据来自 interview_report_dim（dims JSON 已拆成行）
    const dims: any[] = (await statsInterviewDims()) || []
    if (dimsRef.value) {
      dimsChart = echarts.init(dimsRef.value)
      dimsChart.setOption({
        title: { text: '面试各维度平均分', left: 'center', textStyle: { fontSize: 14 } },
        tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
        grid: { left: 40, right: 20, top: 60, bottom: 30 },
        xAxis: { type: 'category', data: dims.map(r => r.name) },
        yAxis: { type: 'value', max: 100 },
        series: [{
          type: 'bar', barWidth: 42,
          data: dims.map(r => r.avgScore),
          label: { show: true, position: 'top', formatter: '{c}' },
          itemStyle: { color: '#7c3aed', borderRadius: [6, 6, 0, 0] }
        }]
      })
    }

    // 学历分布：数据来自 resume_item.degree 生成列
    const facets: any = (await statsTalentFacets()) || {}
    const degrees: any[] = facets.degrees || []
    if (degreeRef.value) {
      degreeChart = echarts.init(degreeRef.value)
      degreeChart.setOption({
        title: { text: '候选人学历分布', left: 'center', textStyle: { fontSize: 14 } },
        tooltip: { trigger: 'item' },
        legend: { bottom: 0 },
        series: [{
          type: 'pie', radius: ['35%', '62%'],
          data: degrees.map(r => ({ name: r.name, value: r.cnt }))
        }]
      })
    }
    window.addEventListener('resize', onResize)
  } finally { loading.value = false }
})
onUnmounted(() => {
  window.removeEventListener('resize', onResize)
  trendChart?.dispose(); pieChart?.dispose(); dimsChart?.dispose(); degreeChart?.dispose()
})
</script>

<style scoped>
/* 使用全局 stat-card / page-header 样式 */
</style>
