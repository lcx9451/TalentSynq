<template>
<div class="page">
  <div class="page-header"><div><div class="ph-title">AI 调用日志</div><div class="ph-desc">每次模型调用的用量与耗时观测</div></div></div>
<el-card v-loading="loading">

    <el-row :gutter="16" class="sums">
      <el-col :span="6"><el-card class="sum"><div class="n">{{ sum.totalCalls ?? '-' }}</div><div class="l">总调用</div></el-card></el-col>
      <el-col :span="6"><el-card class="sum"><div class="n green">{{ sum.successCalls ?? '-' }}</div><div class="l">成功</div></el-card></el-col>
      <el-col :span="6"><el-card class="sum"><div class="n blue">{{ sum.tokensIn ?? '-' }} / {{ sum.tokensOut ?? '-' }}</div><div class="l">Token 用量(入/出)</div></el-card></el-col>
      <el-col :span="6"><el-card class="sum"><div class="n orange">{{ Math.round(sum.avgCostMs ?? 0) }} ms</div><div class="l">平均耗时</div></el-card></el-col>
    </el-row>

    <div class="toolbar">
      <el-select v-model="query.scene" placeholder="场景" clearable style="width:180px" @change="load(1)">
        <el-option v-for="(t, k) in sceneText" :key="k" :value="k" :label="t" />
      </el-select>
      <el-select v-model="query.provider" placeholder="供应商" clearable style="width:150px" @change="load(1)">
        <el-option value="deepseek" label="DeepSeek" /><el-option value="dashscope" label="通义千问" /><el-option value="mock" label="Mock" />
      </el-select>
      <el-button type="primary" @click="load(1)">查询</el-button>
      <div style="flex:1"></div>
      <span class="tip">启用真实模型后，此处可观测每次调用的 token 与耗时</span>
    </div>

    <el-table :data="rows">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column label="场景" width="130"><template #default="{ row }">
        <el-tag size="small">{{ sceneText[row.scene] || row.scene }}</el-tag>
      </template></el-table-column>
      <el-table-column prop="provider" label="供应商" width="110" />
      <el-table-column prop="model" label="模型" width="130" />
      <el-table-column label="Token(入/出)" width="130"><template #default="{ row }">
        {{ row.tokensIn ?? '-' }} / {{ row.tokensOut ?? '-' }}
      </template></el-table-column>
      <el-table-column label="耗时" width="100"><template #default="{ row }">{{ row.costMs }} ms</template></el-table-column>
      <el-table-column label="结果" width="90"><template #default="{ row }">
        <el-tag :type="row.success === 1 ? 'success' : 'danger'" size="small">{{ row.success === 1 ? '成功' : '失败' }}</el-tag>
      </template></el-table-column>
      <el-table-column prop="createTime" label="时间" width="170" />
    </el-table>
    <el-pagination style="margin-top:14px;justify-content:flex-end" background layout="total, prev, pager, next"
      :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load()" />
  </el-card>
</div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { listAiLogs, aiLogSummary } from '@/api/admin'

const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const sum = ref<any>({})
const query = reactive<any>({ pageNum: 1, pageSize: 10, scene: '', provider: '' })
const sceneText: any = {
  RESUME_PARSE: '简历解析', RESUME_OPTIMIZE: '简历优化', RESUME_SCORE: '简历评分',
  RESUME_COMMENT: '简历评语', INTERVIEW_NEXT: '面试追问', INTERVIEW_REPORT: '面试报告', CONFIG_TEST: '配置测试'
}

async function load(p?: number) {
  if (p) query.pageNum = p
  loading.value = true
  try {
    const page: any = await listAiLogs(query)
    rows.value = page.records || []
    total.value = page.total || 0
  } finally { loading.value = false }
}

onMounted(async () => {
  load()
  try { sum.value = await aiLogSummary() } catch {}
})
</script>

<style scoped>
.sums { margin-bottom: 16px; }
.sum { text-align: center; }
.sum .n { font-size: 24px; font-weight: 700; }
.sum .l { color: #999; font-size: 12px; }
.green { color: #67c23a; } .blue { color: #409eff; } .orange { color: #e6a23c; }
.toolbar { display: flex; gap: 10px; align-items: center; margin-bottom: 14px; }
.tip { color: #bbb; font-size: 12px; }
</style>
