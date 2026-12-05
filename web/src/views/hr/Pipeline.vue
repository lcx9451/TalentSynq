<template>
  <div v-loading="loading">
    <el-page-header @back="$router.push('/hr/positions')" style="margin-bottom:14px">
      <template #content><b>{{ position?.name || '筛选池' }}</b><el-tag size="small" style="margin-left:8px">{{ position?.dept }}</el-tag></template>
    </el-page-header>

    <el-row :gutter="12" class="stats">
      <el-col :span="4"><el-card class="st"><div class="n">{{ stats.total }}</div><div class="l">全部</div></el-card></el-col>
      <el-col :span="4"><el-card class="st"><div class="n green">{{ stats.pass }}</div><div class="l">条件符合</div></el-card></el-col>
      <el-col :span="4"><el-card class="st"><div class="n orange">{{ stats.review }}</div><div class="l">待定</div></el-card></el-col>
      <el-col :span="4"><el-card class="st"><div class="n red">{{ stats.out }}</div><div class="l">暂不符合</div></el-card></el-col>
      <el-col :span="4"><el-card class="st"><div class="n blue">{{ stats.interview }}</div><div class="l">约面</div></el-card></el-col>
      <el-col :span="4"><el-card class="st"><div class="n">{{ stats.wait }}</div><div class="l">筛选中</div></el-card></el-col>
    </el-row>

    <el-card>
      <div class="toolbar">
        <el-radio-group v-model="verdict" @change="load(1)">
          <el-radio-button value="">全部</el-radio-button>
          <el-radio-button value="PASS">条件符合</el-radio-button>
          <el-radio-button value="REVIEW">待定</el-radio-button>
          <el-radio-button value="OUT">暂不符合</el-radio-button>
        </el-radio-group>
        <!-- 机构名是前缀匹配（走生成列索引）：输入"字节"能命中"字节跳动"，输"节跳"不行 -->
        <el-input v-model="org" placeholder="按公司/学校筛选，如 华中科技" clearable
                  style="width:230px;margin-left:12px" @keyup.enter="load(1)" @clear="load(1)">
          <template #append><el-button @click="load(1)">筛选</el-button></template>
        </el-input>
        <div style="flex:1"></div>
        <el-upload :show-file-list="false" accept=".pdf,.doc,.docx" multiple :auto-upload="false" :on-change="onFiles">
          <el-button type="success">批量上传简历</el-button>
        </el-upload>
        <el-button type="warning" :disabled="!selection.length" @click="batchComment">批量AI评语 ({{ selection.length }})</el-button>
      </div>

      <el-table :data="rows" @selection-change="(s: any[]) => selection = s">
        <el-table-column type="selection" width="45" />
        <el-table-column label="候选人" min-width="120">
          <template #default="{ row }">{{ row.resumeDigest?.name || row.resumeDigest?.intendedPosition || '-' }}</template>
        </el-table-column>
        <el-table-column label="来源" width="90">
          <template #default="{ row }"><el-tag size="small" :type="row.source === 'APPLY' ? 'primary' : 'info'">{{ row.source === 'APPLY' ? '投递' : '上传' }}</el-tag></template>
        </el-table-column>
        <el-table-column label="学历" width="80"><template #default="{ row }">{{ row.resumeDigest?.highestDegree || '-' }}</template></el-table-column>
        <el-table-column label="年限" width="70"><template #default="{ row }">{{ row.resumeDigest?.yearsTotal ?? '-' }}年</template></el-table-column>
        <el-table-column label="技能" min-width="160">
          <template #default="{ row }">
            <el-tag v-for="s in (row.resumeDigest?.skills || []).slice(0, 5)" :key="s" size="small" style="margin:0 4px 4px 0">{{ s }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="硬过滤" width="110">
          <template #default="{ row }">
            <el-tooltip v-if="row.filterResult" placement="top">
              <template #content>
                命中：{{ (row.filterResult.mustHits || []).join('、') || '无' }}<br />
                缺失：{{ (row.filterResult.mustMiss || []).join('、') || '无' }}<br />
                加分命中：{{ (row.filterResult.plusHits || []).join('、') || '无' }}<br />
                技能命中率 {{ Math.round((row.filterResult.hitRate || 0) * 100) }}%
              </template>
              <el-tag :type="verdictType(row.filterResult.verdict)">{{ verdictText(row.filterResult.verdict) }}</el-tag>
            </el-tooltip>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="AI评语" width="130">
          <template #default="{ row }">
            <el-popover v-if="row.aiComment" placement="left" :width="420" trigger="hover">
              <template #reference><el-button link type="primary">查看评语</el-button></template>
              <p class="pre">{{ row.aiComment }}</p>
            </el-popover>
            <el-button v-else link type="warning" @click="commentOne(row)">生成评语</el-button>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-select :model-value="row.status" size="small" @change="(v: string) => setStatus(row, v)">
              <el-option value="WAIT" label="筛选中" /><el-option value="PASS" label="通过" />
              <el-option value="REJECT" label="淘汰" /><el-option value="INTERVIEW" label="待面试" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="viewResume(row)">查看简历</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination style="margin-top:14px;justify-content:flex-end" background layout="total, prev, pager, next"
        :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load()" />
    </el-card>

    <el-drawer v-model="drawerVisible" size="55%" title="简历详情">
      <ResumeView v-if="detailResume" :resume="detailResume" />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import {
  getPosition, listPositionApplications, uploadResumes, aiComment, aiCommentBatch,
  setApplicationStatus, getApplicationDetail
} from '@/api/job'
import { pollTask, taskIdOf } from '@/api/common'
import ResumeView from '@/components/ResumeView.vue'

const route = useRoute()
const positionId = route.params.id as string

const position = ref<any>(null)
const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const verdict = ref('')
const org = ref('')
const query = reactive({ pageNum: 1, pageSize: 10 })
const selection = ref<any[]>([])
const drawerVisible = ref(false)
const detailResume = ref<any>(null)

// 全量拉取一份用于顶部统计（统计口径为该职位全部候选人，而非当前页）
const allApps = ref<any[]>([])
const stats = computed(() => {
  const s = { total: allApps.value.length, pass: 0, review: 0, out: 0, interview: 0, wait: 0 }
  for (const r of allApps.value) {
    const v = r.filterResult?.verdict
    if (v === 'PASS') s.pass++
    else if (v === 'REVIEW') s.review++
    else if (v === 'OUT') s.out++
    if (r.status === 'INTERVIEW') s.interview++
    if (r.status === 'WAIT') s.wait++
  }
  return s
})

const verdictText = (v: string) => ({ PASS: '符合', REVIEW: '待定', OUT: '不符' } as any)[v] || v
const verdictType = (v: string) => ({ PASS: 'success', REVIEW: 'warning', OUT: 'danger' } as any)[v] || 'info'

async function load(p?: number) {
  if (p) query.pageNum = p
  loading.value = true
  try {
    const page: any = await listPositionApplications(positionId, { ...query, verdict: verdict.value, org: org.value || undefined })
    rows.value = page.records || []
    total.value = page.total || 0
    try {
      const all: any = await listPositionApplications(positionId, { pageNum: 1, pageSize: 1000 })
      allApps.value = all.records || all || []
    } catch {}
  } finally { loading.value = false }
}

const pendingFiles: any[] = []
let uploadTimer: any = null

function onFiles(file: any) {
  if (file?.raw) pendingFiles.push(file.raw)
  if (uploadTimer) clearTimeout(uploadTimer)
  // 防抖：多文件选择时 on-change 会触发多次，停止选择 500ms 后统一上传
  uploadTimer = setTimeout(async () => {
    uploadTimer = null
    if (!pendingFiles.length) return
    const fd = new FormData()
    for (const f of pendingFiles.splice(0)) fd.append('files', f)
    const count = fd.getAll('files').length
    try {
      const resp: any = await uploadResumes(positionId, fd)
      ElNotification.success({ title: '解析中', message: 'AI 正在解析上传的 ' + count + ' 份简历，完成后自动刷新' })
      // 兼容后端返回 {taskId} 或 {taskIds:[...]} 或 {applicationIds:[...]}
      const taskIds: number[] = resp.taskIds || (resp.taskId ? [resp.taskId] : [])
      await Promise.all(taskIds.map((t: any) => pollTask(t).catch(() => {})))
      ElMessage.success('简历解析完成')
    } catch { /* 失败信息已由拦截器弹出 */ } finally { load() }
  }, 500)
}

async function commentOne(row: any) {
  await aiComment(positionId, row.id)
  ElMessage.success('评语已生成')
  load()
}

async function batchComment() {
  await ElMessageBox.confirm('对选中的 ' + selection.value.length + ' 份简历批量生成 AI 评语？', '批量评语', { type: 'info' })
  const resp: any = await aiCommentBatch(positionId, selection.value.map((r: any) => r.id))
  // 后端返回裸 taskId（R<Long>），也可能是 {taskId}/{taskIds:[]}，统一走 taskIdOf 收口
  const taskIds: number[] = Array.isArray(resp)
    ? resp
    : (Array.isArray(resp?.taskIds) ? resp.taskIds : [taskIdOf(resp)].filter((x: any) => x != null))
  ElNotification.success({ title: '评语生成中', message: taskIds.length ? '完成后自动刷新' : '已提交，请稍后刷新查看' })
  await Promise.all(taskIds.map((t: number) => pollTask(t).catch(() => {})))
  ElMessage.success('批量评语完成')
  load()
}

async function setStatus(row: any, v: string) {
  await setApplicationStatus(positionId, row.id, { status: v })
  ElMessage.success('状态已更新')
  load()
}

async function viewResume(row: any) {
  const detail: any = await getApplicationDetail(positionId, row.id)
  detailResume.value = detail.resume || detail
  drawerVisible.value = true
}

onMounted(async () => {
  try { position.value = await getPosition(positionId) } catch {}
  load()
})
</script>

<style scoped>
.stats { margin-bottom: 14px; }
.st { text-align: center; }
.st .n { font-size: 24px; font-weight: 700; }
.st .l { color: #999; font-size: 12px; }
.green { color: #67c23a; } .orange { color: #e6a23c; } .red { color: #f56c6c; } .blue { color: #409eff; }
.toolbar { display: flex; align-items: center; gap: 12px; margin-bottom: 14px; }
.pre { white-space: pre-wrap; margin: 0; }
</style>
