<template>
  <div class="page" v-loading="loading">
    <div class="page-header">
      <div><div class="ph-title">AI 模拟面试</div><div class="ph-desc">真实追问式模拟面试，全程录像并生成深度评估报告</div></div>
      <div class="ph-actions">
        <el-button type="primary" @click="createVisible = true"><el-icon><VideoCamera /></el-icon>&nbsp;开始新面试</el-button>
      </div>
    </div>

    <div v-if="!rows.length && !loading" class="empty-guide">
      <el-empty description="还没有模拟面试，来一场真实感的求职演练吧">
        <el-button type="primary" @click="createVisible = true">立即开始第一场</el-button>
      </el-empty>
    </div>

    <el-row :gutter="16">
      <el-col :span="8" v-for="r in rows" :key="r.id" style="margin-bottom:16px">
        <el-card class="icard" shadow="hover" @click="go(r)" :class="{ clickable: r.status === 'ONGOING' || r.hasReport }">
          <div class="ihead">
            <div class="iicon" :class="{ done: r.status !== 'ONGOING' }">
              <el-icon><VideoCamera /></el-icon>
            </div>
            <div class="imeta">
              <h3>{{ r.direction || r.positionName || '通用面试' }}</h3>
              <p>{{ r.createTime }}</p>
            </div>
            <el-tag size="small" round :type="r.status === 'ONGOING' ? 'warning' : 'info'">
              {{ r.status === 'ONGOING' ? '进行中' : '已结束' }}
            </el-tag>
          </div>
          <div class="iprogress">
            <div class="p-label"><span>问答进度</span><span>{{ r.askedRounds || 0 }} / {{ r.maxRounds || 5 }}</span></div>
            <el-progress :percentage="Math.round(((r.askedRounds || 0) / (r.maxRounds || 5)) * 100)" :show-text="false" :stroke-width="6" />
          </div>
          <div class="ifoot">
            <span v-if="r.hasReport" class="rep-chip"><el-icon><Document /></el-icon>&nbsp;评估报告</span>
            <span v-else-if="r.status !== 'ONGOING'" class="rep-chip none">无报告</span>
            <div style="flex:1"></div>
            <span v-if="r.hasReport" class="go-link sub" @click.stop="$router.push('/candidate/interviews/' + r.id + '/answers')">答题记录</span>
            <div style="flex:1"></div>
            <span class="go-link">
              {{ r.status === 'ONGOING' ? '继续面试 →' : (r.hasReport ? '查看报告 →' : '') }}
            </span>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog v-model="createVisible" title="开始新面试" width="460px">
      <el-form label-position="top">
        <el-form-item label="关联简历（推荐）">
          <el-select v-model="resumeId" placeholder="不关联简历，按方向出通用题" clearable style="width:100%">
            <el-option v-for="r in myResumes" :key="r.id" :value="r.id" :label="r.title" />
          </el-select>
          <div class="form-tip">选定简历后，AI 会围绕你简历里的项目和技能提问，而不是问通用八股</div>
        </el-form-item>
        <el-form-item label="面试方向">
          <el-select v-model="direction" placeholder="选择岗位方向（选了简历可留空）" style="width:100%" clearable>
            <el-option v-for="t in tags" :key="t" :value="t" :label="t" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联职位（可选）">
          <el-select v-model="positionId" placeholder="不关联职位" clearable style="width:100%">
            <el-option v-for="j in myJobs" :key="j.id" :value="j.id" :label="j.name" />
          </el-select>
        </el-form-item>
      </el-form>
      <el-alert type="info" :closable="false" title="面试说明"
        description="最多 5 轮问答，全程摄像头与麦克风录像，AI 根据你的回答动态追问，结束后生成多维度评估报告。请使用 Chrome/Edge 并允许摄像头/麦克风权限。" />
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="create">开始面试</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { listSessions, createSession, questionTags } from '@/api/interview'
import { listMyResumes } from '@/api/resume'
import { listJobs } from '@/api/job'

const router = useRouter()
const rows = ref<any[]>([])
const loading = ref(false)
const createVisible = ref(false)
const creating = ref(false)
const tags = ref<string[]>([])
const direction = ref('')
const positionId = ref<number | null>(null)
const resumeId = ref<number | null>(null)
const myResumes = ref<any[]>([])
const myJobs = ref<any[]>([])

function go(r: any) {
  if (r.status === 'ONGOING') router.push('/candidate/interviews/' + r.id + '/room')
  else if (r.hasReport) router.push('/candidate/interviews/' + r.id + '/report')
}

async function load() {
  loading.value = true
  try {
    const resp: any = await listSessions()
    rows.value = Array.isArray(resp) ? resp : resp?.records || []
  } finally { loading.value = false }
}

async function create() {
  if (!resumeId.value && !positionId.value && !direction.value) {
    return ElMessage.warning('请选择简历、面试方向或关联职位（至少一项）')
  }
  creating.value = true
  try {
    const data: any = { direction: direction.value || undefined }
    if (positionId.value) data.positionId = positionId.value
    if (resumeId.value) data.resumeId = resumeId.value
    const resp: any = await createSession(data)
    router.push('/candidate/interviews/' + resp.sessionId + '/room')
  } finally { creating.value = false }
}

onMounted(async () => {
  load()
  try { tags.value = (await questionTags()) || [] } catch {}
  try { myJobs.value = ((await listJobs({ pageNum: 1, pageSize: 50 }))?.records) || [] } catch {}
  try { myResumes.value = (await listMyResumes()) || [] } catch {}
})
</script>

<style scoped>
.empty-guide { background: #fff; border: 1px dashed var(--zhida-border); border-radius: var(--zhida-radius); padding: 30px 0 40px; }
.icard { cursor: default; transition: transform .18s ease, box-shadow .18s ease; }
.icard.clickable:hover { transform: translateY(-3px); box-shadow: var(--zhida-shadow-hover); }
.ihead { display: flex; align-items: center; gap: 12px; margin-bottom: 14px; }
.iicon {
  width: 42px; height: 42px; border-radius: 10px; flex-shrink: 0;
  background: linear-gradient(135deg, #f59e0b, #ea580c); color: #fff;
  display: flex; align-items: center; justify-content: center; font-size: 19px;
}
.iicon.done { background: linear-gradient(135deg, #94a3b8, #64748b); }
.imeta { flex: 1; }
.imeta h3 { margin: 0 0 2px; font-size: 15px; }
.imeta p { margin: 0; color: var(--zhida-text-3); font-size: 12px; }
.iprogress { margin-bottom: 12px; }
.p-label { display: flex; justify-content: space-between; color: var(--zhida-text-3); font-size: 12px; margin-bottom: 5px; }
.ifoot { display: flex; align-items: center; gap: 8px; border-top: 1px solid var(--zhida-border); padding-top: 11px; }
.rep-chip {
  display: inline-flex; align-items: center; gap: 3px;
  color: #16a34a; background: #f0fdf4; border-radius: 12px;
  font-size: 12px; padding: 2px 10px;
}
.rep-chip.none { color: var(--zhida-text-3); background: var(--zhida-bg); }
.go-link { color: var(--zhida-primary); font-size: 13px; font-weight: 500; }
.go-link.sub { color: var(--zhida-text-2); font-weight: 400; cursor: pointer; }
.go-link.sub:hover { color: var(--zhida-primary); }
.form-tip { color: var(--zhida-text-3); font-size: 12px; line-height: 1.6; margin-top: 4px; }
</style>
