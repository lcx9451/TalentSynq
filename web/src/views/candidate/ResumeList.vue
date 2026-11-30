<template>
  <div v-loading="loading">
    <div class="page-header"><div><div class="ph-title">我的简历</div><div class="ph-desc">管理你的求职简历，支持 AI 优化与一键导出</div></div></div>
    <div class="toolbar">
      <el-button type="primary" @click="createVisible = true">新建简历</el-button>
      <el-upload :show-file-list="false" accept=".pdf,.doc,.docx" :auto-upload="false" :on-change="onFile">
        <el-button type="success">上传简历解析（PDF/Word）</el-button>
      </el-upload>
    </div>
    <el-empty v-if="!rows.length && !loading" description="还没有简历，新建或上传一份开始吧" />
    <el-row :gutter="16">
      <el-col :span="8" v-for="r in rows" :key="r.id">
        <el-card class="rcard">
          <h3>{{ r.title }}</h3>
          <p class="meta">更新于 {{ r.updateTime || '-' }}</p>
          <div class="ops">
            <el-button size="small" type="primary" @click="$router.push('/candidate/resumes/' + r.id + '/editor')">编辑</el-button>
            <el-button size="small" type="warning" @click="$router.push('/candidate/resumes/' + r.id + '/ai')">AI助手</el-button>
            <el-button size="small" @click="exportPdf(r)">导出PDF</el-button>
            <el-button size="small" type="danger" @click="remove(r)">删除</el-button>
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
import { listMyResumes, createResume, deleteResume, uploadResume, downloadResumePdf } from '@/api/resume'
import { pollTask } from '@/api/common'

const router = useRouter()
const rows = ref<any[]>([])
const loading = ref(false)
const createVisible = ref(false)
const newTitle = ref('')
const parsingVisible = ref(false)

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
    await pollTask(resp.taskId)
    ElNotification.success({ title: '解析完成', message: '可点击编辑查看与完善' })
  } catch { /* 失败信息已由拦截器弹出 */ }
  parsingVisible.value = false
  load()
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
.rcard h3 { margin: 0 0 6px; }
.meta { color: #999; font-size: 12px; margin: 0 0 12px; }
.ops { display: flex; flex-wrap: wrap; gap: 6px; }
</style>
