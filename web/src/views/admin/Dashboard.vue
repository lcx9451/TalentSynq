<template>
  <div v-loading="loading">
    <el-row :gutter="16">
      <el-col :span="6" v-for="card in cards" :key="card.key">
        <el-card class="stat"><div class="num">{{ overview[card.key] ?? '-' }}</div><div class="label">{{ card.label }}</div></el-card>
      </el-col>
    </el-row>
    <el-row :gutter="16" style="margin-top:16px">
      <el-col :span="12"><el-card><div ref="trendRef" style="height:340px" /></el-card></el-col>
      <el-col :span="12"><el-card><div ref="pieRef" style="height:340px" /></el-card></el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import * as echarts from 'echarts'
import { statsOverview, statsInterviewTrend, statsApplicationStatus } from '@/api/admin'

const loading = ref(false)
const overview = ref<any>({})
const cards = [
  { key: 'users', label: '用户总数' },
  { key: 'candidates', label: '求职者' },
  { key: 'hrs', label: 'HR' },
  { key: 'resumes', label: '简历数' },
  { key: 'positions', label: '在招职位' },
  { key: 'applications', label: '投递总数' },
  { key: 'interviews', label: '面试场次' },
  { key: 'aiCalls', label: 'AI调用次数' }
]
const trendRef = ref<HTMLDivElement>()
const pieRef = ref<HTMLDivElement>()
let trendChart: echarts.ECharts | null = null
let pieChart: echarts.ECharts | null = null
const statusText: any = { WAIT: '筛选中', PASS: '通过', REJECT: '淘汰', INTERVIEW: '约面' }

function onResize() { trendChart?.resize(); pieChart?.resize() }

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
    window.addEventListener('resize', onResize)
  } finally { loading.value = false }
})
onUnmounted(() => { window.removeEventListener('resize', onResize); trendChart?.dispose(); pieChart?.dispose() })
</script>

<style scoped>
.stat { text-align: center; }
.stat .num { font-size: 28px; font-weight: 700; color: #303133; }
.stat .label { color: #909399; font-size: 13px; margin-top: 4px; }
</style>
