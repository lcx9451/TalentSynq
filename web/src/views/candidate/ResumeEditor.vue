<template>
  <div v-loading="loading">
    <el-card>
      <div class="head">
        <el-button link @click="$router.push('/candidate/resumes')"><el-icon><ArrowLeft /></el-icon>返回列表</el-button>
        <el-input v-model="form.title" style="width:280px" />
        <div style="flex:1"></div>
        <el-upload :show-file-list="false" accept=".pdf,.doc,.docx" :auto-upload="false" :on-change="onFile">
          <el-button type="success">上传文件重新解析</el-button>
        </el-upload>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </div>
    </el-card>

    <el-card style="margin-top:14px">
      <h4>基本信息</h4>
      <el-form inline>
        <el-form-item label="姓名"><el-input v-model="base.name" /></el-form-item>
        <el-form-item label="电话"><el-input v-model="base.phone" /></el-form-item>
        <el-form-item label="邮箱"><el-input v-model="base.email" /></el-form-item>
        <el-form-item label="求职意向"><el-input v-model="base.intendedPosition" style="width:200px" /></el-form-item>
      </el-form>
      <h4>个人优势</h4>
      <el-input v-model="form.summary" type="textarea" :rows="4" placeholder="3行内的亮点摘要" />
    </el-card>

    <el-card v-for="sec in sections" :key="sec.type" style="margin-top:14px">
      <div class="sechead"><h4>{{ sec.title }}</h4><el-button size="small" type="primary" @click="openItem(sec.type)">新增</el-button></div>
      <el-empty v-if="!itemsOf(sec.type).length" :image-size="48" description="暂无内容" />
      <div v-for="(it, idx) in itemsOf(sec.type)" :key="it.id" class="item">
        <div class="line1"><b>{{ sec.main(it.content) }}</b><span class="time">{{ it.content?.startDate }} ~ {{ it.content?.endDate || '至今' }}</span></div>
        <div class="line2">{{ sec.sub(it.content) }}</div>
        <p class="hl">{{ it.content?.highlights }}</p>
        <div>
          <el-button link type="primary" @click="openItem(sec.type, it)">编辑</el-button>
          <el-button link type="primary" :disabled="idx === 0" @click="moveItem(sec.type, it, -1)">上移</el-button>
          <el-button link type="primary" :disabled="idx === itemsOf(sec.type).length - 1" @click="moveItem(sec.type, it, 1)">下移</el-button>
          <el-button link type="danger" @click="removeItem(it)">删除</el-button>
        </div>
      </div>
    </el-card>

    <el-card style="margin-top:14px">
      <div class="sechead"><h4>技能</h4></div>
      <el-tag v-for="s in skills" :key="s.id" closable style="margin:0 8px 8px 0" @close="removeSkill(s)">
        {{ s.name }}<i v-if="s.level" style="font-style:normal;color:#999"> · {{ s.level }}</i>
      </el-tag>
      <div class="skilladd">
        <el-input v-model="skillName" placeholder="技能名" style="width:160px" @keyup.enter="addSkill" />
        <el-select v-model="skillLevel" style="width:100px"><el-option value="了解" /><el-option value="熟练" /><el-option value="精通" /></el-select>
        <el-button type="primary" @click="addSkill">添加</el-button>
      </div>
    </el-card>

    <el-dialog v-model="itemVisible" :title="(editingItemId ? '编辑' : '新增') + curSectionTitle" width="560px">
      <el-form label-width="90px">
        <template v-if="curType === 'EDU'">
          <el-form-item label="学校"><el-input v-model="itemForm.school" /></el-form-item>
          <el-form-item label="专业"><el-input v-model="itemForm.major" /></el-form-item>
          <el-form-item label="学历"><el-select v-model="itemForm.degree"><el-option v-for="d in ['大专','本科','硕士','博士']" :key="d" :value="d" :label="d" /></el-select></el-form-item>
        </template>
        <template v-else-if="curType === 'WORK'">
          <el-form-item label="公司"><el-input v-model="itemForm.company" /></el-form-item>
          <el-form-item label="职位"><el-input v-model="itemForm.title" /></el-form-item>
        </template>
        <template v-else>
          <el-form-item label="项目名"><el-input v-model="itemForm.name" /></el-form-item>
          <el-form-item label="角色"><el-input v-model="itemForm.role" /></el-form-item>
        </template>
        <el-form-item label="时间段">
          <el-date-picker v-model="itemForm.startDate" type="month" value-format="YYYY-MM" placeholder="开始" style="width:45%" />
          <span> ~ </span>
          <el-date-picker v-model="itemForm.endDate" type="month" value-format="YYYY-MM" placeholder="结束(空=至今)" style="width:45%" />
        </el-form-item>
        <el-form-item label="内容描述"><el-input v-model="itemForm.highlights" type="textarea" :rows="4" placeholder="职责与成果，建议量化" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="itemVisible = false">取消</el-button>
        <el-button type="primary" @click="saveItem">保存</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElNotification } from 'element-plus'
import {
  getResume, updateResume, addResumeItem, updateResumeItem, deleteResumeItem,
  saveSkills, deleteSkill, sortResumeItem, uploadResume
} from '@/api/resume'
import { pollTask } from '@/api/common'

const route = useRoute()
const router = useRouter()
const id = route.params.id as string
const loading = ref(false)
const saving = ref(false)
const form = reactive<any>({ title: '', summary: '', baseInfo: '' })
const base = reactive<any>({ name: '', phone: '', email: '', intendedPosition: '' })
const items = ref<any[]>([])
const skills = ref<any[]>([])
/** 技能新增输入框：模板里 v-model 绑的就是这两个 ref（此前漏声明，"添加技能"点了会报错） */
const skillName = ref('')
const skillLevel = ref('熟练')

const sections = [
  { type: 'EDU', title: '教育经历', main: (c: any) => c?.school || '-', sub: (c: any) => [c?.major, c?.degree].filter(Boolean).join(' · ') },
  { type: 'WORK', title: '工作经历', main: (c: any) => c?.company || '-', sub: (c: any) => c?.title || '' },
  { type: 'PROJECT', title: '项目经历', main: (c: any) => c?.name || '-', sub: (c: any) => c?.role ? '角色：' + c.role : '' }
]
const itemsOf = (t: string) => items.value.filter((i: any) => i.type === t).sort((a: any, b: any) => (a.sort || 0) - (b.sort || 0))

const curType = ref('EDU')
const curSectionTitle = computed(() => sections.find(s => s.type === curType.value)?.title || '')
const itemVisible = ref(false)
const itemForm = reactive<any>({})
let editingItemId: number | null = null

function openItem(type: string, it?: any) {
  curType.value = type
  editingItemId = it?.id || null
  const c = it?.content || {}
  Object.assign(itemForm, { school: '', major: '', degree: '', company: '', title: '', name: '', role: '', startDate: '', endDate: '', highlights: '', ...c })
  itemVisible.value = true
}

async function saveItem() {
  const content = JSON.stringify(itemForm)
  if (editingItemId) await updateResumeItem(id, editingItemId, { content })
  else await addResumeItem(id, { type: curType.value, content })
  ElMessage.success('已保存')
  itemVisible.value = false
  load()
}

// 模块内排序：sort 是同类型内序号，必须走 /items/{itemId}/sort 专用接口
//（/items/{itemId} 只接受 content，传 sort 会被后端 400 "模块内容不能为空" 拒掉）
async function moveItem(type: string, it: any, dir: -1 | 1) {
  const list = itemsOf(type)
  const idx = list.findIndex((x: any) => x.id === it.id)
  const swap = list[idx + dir]
  if (!swap) return
  await sortResumeItem(id, it.id, idx + dir)
  await sortResumeItem(id, swap.id, idx)
  load()
}

async function removeItem(it: any) {
  await deleteResumeItem(id, it.id)
  ElMessage.success('已删除')
  load()
}

async function addSkill() {
  if (!skillName.value.trim()) return ElMessage.warning('请输入技能名')
  const updated: any = await saveSkills(id, [
    ...skills.value.map(s => ({ name: s.name, level: s.level })),
    { name: skillName.value.trim(), level: skillLevel.value }
  ])
  if (Array.isArray(updated)) skills.value = updated
  else load()
  skillName.value = ''
  ElMessage.success('已添加')
}

async function removeSkill(s: any) {
  if (s.id) { await deleteSkill(id, s.id); load() }
}

async function onFile(file: any) {
  const raw = file.raw
  if (!raw) return
  const fd = new FormData()
  fd.append('file', raw)
  fd.append('title', form.title || '')
  const resp: any = await uploadResume(fd)
  ElNotification.success({ title: '解析中', message: '已创建新简历并开始解析，完成后自动跳转' })
  try {
    await pollTask(resp.taskId)
    const newId = resp.resumeId
    if (newId != null) router.push('/candidate/resumes/' + newId + '/editor')
  } catch { /* 失败信息已由拦截器弹出 */ }
}

async function save() {
  saving.value = true
  try {
    await updateResume(id, { title: form.title, summary: form.summary, baseInfo: JSON.stringify(base) })
    ElMessage.success('已保存')
  } finally { saving.value = false }
}

function safeParse(v: any): any {
  if (v == null) return {}
  if (typeof v === 'object') return v
  try { return JSON.parse(v) || {} } catch { return {} }
}

async function load() {
  loading.value = true
  try {
    const r: any = await getResume(id)
    form.title = r.title
    form.summary = r.summary
    Object.assign(base, { name: '', phone: '', email: '', intendedPosition: '', ...safeParse(r.baseInfo) })
    items.value = r.items || []
    skills.value = r.skills || []
  } finally { loading.value = false }
}

onMounted(load)
</script>

<style scoped>
.head { display: flex; align-items: center; gap: 12px; }
.sechead { display: flex; justify-content: space-between; align-items: center; }
.item { border-bottom: 1px dashed #eee; padding: 8px 0; }
.line1 { display: flex; justify-content: space-between; }
.time { color: #999; font-size: 12px; }
.line2 { color: #666; font-size: 13px; }
.hl { white-space: pre-wrap; font-size: 13px; color: #444; margin: 4px 0; }
.skilladd { display: flex; gap: 8px; margin-top: 8px; }
</style>
