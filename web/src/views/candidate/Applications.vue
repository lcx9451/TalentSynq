<template>
<div class="page">
  <div class="page-header"><div><div class="ph-title">我的投递</div><div class="ph-desc">跟踪每份投递的筛选进展与 AI 评语</div></div></div>
<el-card v-loading="loading">

    <el-empty v-if="!rows.length && !loading" description="还没有投递记录，去职位广场看看吧" />
    <el-table v-else :data="rows">
      <el-table-column prop="positionName" label="职位" min-width="140" />
      <el-table-column prop="createTime" label="投递时间" width="170" />
      <el-table-column label="硬过滤结论" width="120">
        <template #default="{ row }">
          <el-tooltip v-if="frOf(row)" placement="top">
            <template #content>
              学历{{ frOf(row).eduPass ? '达标' : '不达标' }} · 年限{{ frOf(row).yearsPass ? '达标' : '不达标' }}({{ frOf(row).yearsTotal || 0 }}年)
              <br />命中：{{ (frOf(row).mustHits || []).join('、') || '无' }}
              <br />缺失：{{ (frOf(row).mustMiss || []).join('、') || '无' }}
              <br />加分：{{ (frOf(row).plusHits || []).join('、') || '无' }} · 技能命中率 {{ Math.round((frOf(row).hitRate || 0) * 100) }}%
            </template>
            <el-tag :type="verdictType(frOf(row).verdict)">{{ verdictText(frOf(row).verdict) }}</el-tag>
          </el-tooltip>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column label="AI评语" width="120">
        <template #default="{ row }">
          <el-popover v-if="row.aiComment" placement="top" :width="380" trigger="hover">
            <template #reference><el-button link type="primary">查看评语</el-button></template>
            <p class="pre">{{ row.aiComment }}</p>
          </el-popover>
          <span v-else style="color:#999">AI评估中</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="hrRemark" label="HR备注" show-overflow-tooltip />
    </el-table>
  </el-card>
</div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { myApplications } from '@/api/job'

const rows = ref<any[]>([])
const loading = ref(false)
// 后端 my-applications 的 filterResult 是 JSON 字符串，统一解析
function frOf(row: any) {
  if (!row?.filterResult) return null
  if (typeof row.filterResult === 'string') { try { return JSON.parse(row.filterResult) } catch { return null } }
  return row.filterResult
}
const verdictText = (v: string) => ({ PASS: '条件符合', REVIEW: '待定', OUT: '暂不符合' } as any)[v] || v
const verdictType = (v: string) => ({ PASS: 'success', REVIEW: 'warning', OUT: 'danger' } as any)[v] || 'info'
const statusTextF = { WAIT: '筛选中', PASS: '通过', REJECT: '不合适', INTERVIEW: '约面试' }
const statusText = (s: string) => (statusTextF as any)[s] || s
const statusType = (s: string) => ({ WAIT: 'info', PASS: 'success', REJECT: 'danger', INTERVIEW: 'warning' } as any)[s] || 'info'

onMounted(async () => {
  loading.value = true
  try {
    const resp: any = await myApplications()
    rows.value = Array.isArray(resp) ? resp : resp?.records || []
  } finally { loading.value = false }
})
</script>

<style scoped>.pre { white-space: pre-wrap; margin: 0; }</style>
