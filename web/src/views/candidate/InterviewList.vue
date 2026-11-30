<template>
  <div v-loading="loading">
    <div class="page-header"><div><div class="ph-title">AI 模拟面试</div><div class="ph-desc">真实追问式模拟面试与深度评估报告</div></div></div>
    <div class="toolbar"><el-button type="primary" @click="createVisible = true">开始新面试</el-button></div>
    <el-empty v-if="!rows.length && !loading" description="还没有模拟面试记录" />
    <el-table v-else :data="rows">
      <el-table-column label="方向/职位" min-width="140">
        <template #default="{ row }">{{ row.direction || row.positionName || '通用面试' }}</template>
      </el-table-column>
      <el-table-column label="进度" width="100">
        <template #default="{ row }">{{ row.askedRounds || '-' }} / {{ row.maxRounds || 5 }} 问</template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ONGOING' ? 'warning' : 'info'">{{ row.status === 'ONGOING' ? '进行中' : '已结束' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="报告" width="90">
        <template #default="{ row }">
          <el-tag v-if="row.hasReport" type="success">已生成</el-tag><span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" width="170" />
      <el-table-column label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.status === 'ONGOING'" size="small" type="warning" @click="$router.push('/candidate/interviews/' + row.id + '/room')">继续面试</el-button>
          <el-button v-if="row.hasReport" size="small" type="success" @click="$router.push('/candidate/interviews/' + row.id + '/report')">查看报告</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="createVisible" title="开始新面试" width="440px">
      <el-form label-width="90px">
        <el-form-item label="关联职位">
          <el-select v-model="positionId" placeholder="不关联（可选）" clearable style="width:100%">
            <el-option v-for="j in myJobs" :key="j.id" :value="j.id" :label="j.name" />
          </el-select>
        </el-form-item>
        <el-form-item label="面试方向">
          <el-select v-model="direction" placeholder="选择岗位方向" style="width:100%">
            <el-option v-for="t in tags" :key="t" :value="t" :label="t" />
          </el-select>
        </el-form-item>
      </el-form>
      <p class="tip">说明：最多 5 轮问答，全程摄像头与麦克风开启并录像，结束后 AI 生成评估报告。请使用 Chrome/Edge 浏览器并允许摄像头/麦克风权限。</p>
      <template #footer><el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="create">开始</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { listSessions, createSession, questionTags } from '@/api/interview'
import { listJobs } from '@/api/job'

const router = useRouter()
const rows = ref<any[]>([])
const loading = ref(false)
const createVisible = ref(false)
const creating = ref(false)
const tags = ref<string[]>([])
const direction = ref('')
const positionId = ref<number | null>(null)
const myJobs = ref<any[]>([])

async function load() {
  loading.value = true
  try {
    const resp: any = await listSessions()
    rows.value = Array.isArray(resp) ? resp : resp?.records || []
  } finally { loading.value = false }
}

async function create() {
  if (!positionId.value && !direction.value) return ElMessage.warning('请选择面试方向或关联职位')
  creating.value = true
  try {
    const data: any = { direction: direction.value || undefined }
    if (positionId.value) data.positionId = positionId.value
    const resp: any = await createSession(data)
    router.push('/candidate/interviews/' + resp.sessionId + '/room')
  } finally { creating.value = false }
}

onMounted(async () => {
  load()
  try { tags.value = (await questionTags()) || [] } catch {}
  try { myJobs.value = ((await listJobs({ pageNum: 1, pageSize: 50 }))?.records) || [] } catch {}
})
</script>

<style scoped>
.toolbar { margin-bottom: 16px; }
.tip { color: #999; font-size: 12px; margin: 8px 0 0; }
</style>
