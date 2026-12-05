<template>
  <div>
    <div class="page-header"><div><div class="ph-title">我的简历</div><div class="ph-desc">管理你的求职简历，支持 AI 优化与一键导出</div></div></div>
    <div class="toolbar">
      <el-button type="primary" @click="createVisible = true"><el-icon><Plus /></el-icon>&nbsp;新建简历</el-button>
      <el-upload :show-file-list="false" accept=".pdf,.doc,.docx" :auto-upload="false" :on-change="onFile">
        <el-button plain><el-icon><Upload /></el-icon>&nbsp;上传简历解析（PDF/Word）</el-button>
      </el-upload>
    </div>

    <!-- 首次加载用骨架屏：比一个转圈更能说明"马上要出的是什么" -->
    <el-row v-if="loading && !rows.length" :gutter="16">
      <el-col :span="8" v-for="n in 3" :key="n" style="margin-bottom:16px">
        <el-card shadow="never">
          <el-skeleton animated>
            <template #template>
              <div style="display:flex;gap:12px;align-items:center;margin-bottom:14px">
                <el-skeleton-item variant="rect" style="width:42px;height:42px;border-radius:10px" />
                <div style="flex:1">
                  <el-skeleton-item variant="h3" style="width:70%;margin-bottom:6px" />
                  <el-skeleton-item variant="text" style="width:45%" />
                </div>
              </div>
              <el-skeleton-item variant="button" style="width:28%;margin-right:8px" />
              <el-skeleton-item variant="button" style="width:28%" />
            </template>
          </el-skeleton>
        </el-card>
      </el-col>
    </el-row>

    <div v-if="!rows.length && !loading" class="empty-guide">
      <el-empty description="还没有简历，两步开启求职之旅">
        <div class="empty-actions">
          <el-button type="primary" @click="createVisible = true">手动新建</el-button>
          <el-upload :show-file-list="false" accept=".pdf,.doc,.docx" :auto-upload="false" :on-change="onFile">
            <el-button type="primary" plain>上传已有简历（AI 自动解析）</el-button>
          </el-upload>
        </div>
      </el-empty>
    </div>
    <el-row :gutter="16">
      <el-col :span="8" v-for="r in rows" :key="r.id" style="margin-bottom:16px">
        <el-card class="rcard" shadow="hover">
          <div class="rhead">
            <div class="ricon"><el-icon><Document /></el-icon></div>
            <div class="rmeta">
              <h3>{{ r.title }}</h3>
              <p>更新于 {{ r.updateTime || '-' }}</p>
            </div>
            <el-tag v-if="parseFailed(r)" size="small" type="danger" effect="light" round>解析未完成</el-tag>
          </div>
          <div class="rops">
            <el-button size="small" type="primary" plain @click="$router.push('/candidate/resumes/' + r.id + '/editor')">编辑</el-button>
            <el-button size="small" type="primary" plain class="ai-btn" @click="$router.push('/candidate/resumes/' + r.id + '/ai')">AI助手</el-button>
            <el-button v-if="parseFailed(r)" size="small" type="warning" plain :loading="retrying === r.id" @click="retry(r)">重新解析</el-button>
            <el-button size="small" plain @click="exportPdf(r)">导出PDF</el-button>
            <el-button size="small" type="danger" link @click="remove(r)">删除</el-button>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog v-model="createVisible" title="新建简历" width="420px">
      <el-input v-model="newTitle" placeholder="简历标题，如：Java后端版" />
      <template #footer><el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" @click="create">创建</el-button></template>
    </el-dialog>

    <el-dialog v-model="parsingVisible" title="简历解析中" width="360px" :close-on-click-modal="false">
      <div style="text-align:center;padding:8px 0">
        <p style="margin:0 0 14px;color:#666">AI 正在解析简历内容（教育/工作/项目经历与技能），完成后自动刷新列表。</p>
        <el-progress :percentage="100" status="warning" :show-text="false" :indeterminate="true" :duration="2" />
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import { listMyResumes, createResume, deleteResume, uploadResume, downloadResumePdf, reparseResume } from '@/api/resume'
import { pollTask, taskIdOf } from '@/api/common'

const router = useRouter()
const rows = ref<any[]>([])
const loading = ref(false)
const createVisible = ref(false)
const newTitle = ref('')
const parsingVisible = ref(false)
const retrying = ref<number | null>(null)

/** 有原件但没解析成功 = 可重试。手工新建的简历没有原件，不该出现这个按钮。 */
function parseFailed(r: any) {
  return !!r.fileObjectKey && r.status !== 'COMPLETED'
}

async function load() {
  loading.value = true
  try { rows.value = (await listMyResumes()) || [] } finally { loading.value = false }
}

async function create() {
  if (!newTitle.value.trim()) return ElMessage.warning('请输入标题')
  const resp: any = await createResume({ title: newTitle.value.trim() })
  createVisible.value = false
  newTitle.value = ''
  // 兼容后端直接返回 id 或返回 {id} / {resumeId} 对象
  const newId = typeof resp === 'object' && resp !== null ? (resp.id ?? resp.resumeId) : resp
  if (newId != null) router.push('/candidate/resumes/' + newId + '/editor')
  else load()
}

async function onFile(file: any) {
  const raw = file.raw
  if (!raw) return
  const fd = new FormData()
  fd.append('file', raw)
  const resp: any = await uploadResume(fd)
  parsingVisible.value = true
  try {
    const tid = taskIdOf(resp)
    if (tid == null) throw new Error('后端未返回任务 id')
    await pollTask(tid)
    ElNotification.success({ title: '解析完成', message: '可点击编辑查看与完善' })
  } catch (e: any) {
    // 解析失败不是"静默结束"：告诉用户原因，并指出下一步能点哪里
    ElNotification.error({ title: '解析失败', message: (e?.message || '未知原因') + '，可点列表里的「重新解析」重试' })
  }
  parsingVisible.value = false
  load()
}

/** 复用已上传原件重跑解析：不用让用户再找一遍文件 */
async function retry(r: any) {
  retrying.value = r.id
  parsingVisible.value = true
  try {
    const resp: any = await reparseResume(r.id)
    const tid = taskIdOf(resp)
    if (tid == null) throw new Error('后端未返回任务 id')
    await pollTask(tid)
    ElNotification.success({ title: '重新解析完成', message: '内容已刷新' })
  } catch (e: any) {
    ElNotification.error({ title: '仍然失败', message: (e?.message || '未知原因') })
  } finally {
    parsingVisible.value = false
    retrying.value = null
    load()
  }
}

async function exportPdf(r: any) {
  await downloadResumePdf(r.id)
}

async function remove(r: any) {
  await ElMessageBox.confirm('确认删除简历「' + r.title + '」？', '提示', { type: 'warning' })
  await deleteResume(r.id)
  ElMessage.success('已删除')
  load()
}

onMounted(load)
</script>

<style scoped>
.toolbar { display: flex; gap: 12px; margin-bottom: 16px; }
.rcard { margin-bottom: 16px; }
.rhead { display: flex; align-items: center; gap: 12px; margin-bottom: 14px; }
.ricon {
  width: 42px; height: 42px; border-radius: 10px; flex-shrink: 0;
  background: var(--zhida-primary-soft); color: var(--zhida-primary);
  display: flex; align-items: center; justify-content: center; font-size: 20px;
}
.rmeta h3 { margin: 0 0 3px; font-size: 15px; }
.rmeta p { color: var(--zhida-text-3); font-size: 12px; margin: 0; }
.rops { display: flex; gap: 8px; align-items: center; border-top: 1px solid var(--zhida-border); padding-top: 12px; }
.ai-btn { color: #7c3aed; border-color: #ddd6fe; background: #faf5ff; }
.ai-btn:hover { color: #6d28d9; border-color: #c4b5fd; }
.empty-guide { background: #fff; border: 1px dashed var(--zhida-border); border-radius: var(--zhida-radius); padding: 30px 0 40px; margin-bottom: 16px; }
.empty-actions { display: flex; gap: 12px; justify-content: center; }
</style>
