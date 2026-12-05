<template>
<div class="page">
  <div class="page-header"><div><div class="ph-title">职位管理</div><div class="ph-desc">发布职位并配置硬性筛选条件</div></div></div>
<el-card v-loading="loading">

    <div class="toolbar"><el-button type="primary" @click="openEdit()">发布新职位</el-button></div>
    <el-empty v-if="!rows.length && !loading" description="还没有发布职位" />
    <el-table v-else :data="rows">
      <el-table-column prop="name" label="职位" min-width="140" />
      <el-table-column prop="dept" label="部门" width="110" />
      <el-table-column prop="salaryRange" label="薪资" width="120" />
      <el-table-column prop="location" label="地点" width="110" />
      <el-table-column label="在招" width="80">
        <template #default="{ row }">
          <el-switch :model-value="row.status === 'OPEN'" @change="(v: any) => toggle(row, v)" />
        </template>
      </el-table-column>
      <el-table-column prop="createTime" label="发布时间" width="170" />
      <el-table-column label="操作" width="230" fixed="right">
        <template #default="{ row }">
          <el-button size="small" type="success" @click="$router.push('/hr/positions/' + row.id + '/pipeline')">筛选池</el-button>
          <el-button size="small" @click="openEdit(row)">编辑</el-button>
          <el-button size="small" type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination style="margin-top:14px;justify-content:flex-end" background layout="total, prev, pager, next"
      :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />

    <el-dialog v-model="editVisible" :title="editForm.id ? '编辑职位' : '发布新职位'" width="640px">
      <el-form label-width="100px">
        <el-form-item label="职位名称"><el-input v-model="editForm.name" /></el-form-item>
        <el-form-item label="部门"><el-input v-model="editForm.dept" /></el-form-item>
        <el-form-item label="薪资范围"><el-input v-model="editForm.salaryRange" placeholder="如 20k-35k" /></el-form-item>
        <el-form-item label="工作地点"><el-input v-model="editForm.location" /></el-form-item>
        <el-form-item label="职位描述(JD)">
          <div style="width:100%">
            <el-input v-model="editForm.jdDesc" type="textarea" :rows="5" />
            <div style="margin-top:6px;display:flex;align-items:center;gap:8px">
              <el-button size="small" :loading="parsing" :disabled="!editForm.id" @click="aiParseJd">AI 解析 JD</el-button>
              <span class="tip">{{ editForm.id ? '抽取学历 / 年限 / 技能，填入下方硬性条件（可手改）' : '先保存职位，再解析' }}</span>
            </div>
          </div>
        </el-form-item>
        <el-divider content-position="left">硬性筛选条件</el-divider>
        <el-form-item label="最低学历">
          <el-select v-model="rules.minEducation" style="width:160px">
            <el-option v-for="d in ['不限','大专','本科','硕士','博士']" :key="d" :value="d" :label="d" />
          </el-select>
        </el-form-item>
        <el-form-item label="最低年限"><el-input-number v-model="rules.minYears" :min="0" :max="20" /> 年</el-form-item>
        <el-form-item label="必备技能">
          <div class="tags"><el-tag v-for="s in rules.mustSkills" :key="s" closable @close="rules.mustSkills.splice(rules.mustSkills.indexOf(s), 1)">{{ s }}</el-tag>
          <el-input v-model="mustInput" size="small" style="width:120px" placeholder="回车添加" @keyup.enter="addTag(rules.mustSkills, mustInput); mustInput = ''" /></div>
        </el-form-item>
        <el-form-item label="加分技能">
          <div class="tags"><el-tag v-for="s in rules.plusSkills" :key="s" closable type="success" @close="rules.plusSkills.splice(rules.plusSkills.indexOf(s), 1)">{{ s }}</el-tag>
          <el-input v-model="plusInput" size="small" style="width:120px" placeholder="回车添加" @keyup.enter="addTag(rules.plusSkills, plusInput); plusInput = ''" /></div>
        </el-form-item>
      </el-form>
      <template #footer><el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button></template>
    </el-dialog>
  </el-card>
</div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listMyPositions, savePosition, updatePosition, deletePosition, parseJd } from '@/api/job'

const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ pageNum: 1, pageSize: 10 })
const editVisible = ref(false)
const editForm = reactive<any>({})
const rules = reactive<any>({ minEducation: '不限', minYears: 0, mustSkills: [] as string[], plusSkills: [] as string[] })
const mustInput = ref('')
const plusInput = ref('')
const parsing = ref(false)

async function aiParseJd() {
  if (!editForm.id) return
  parsing.value = true
  try {
    const r: any = await parseJd(editForm.id)
    rules.minEducation = r.minEducation || '不限'
    rules.minYears = r.minYears ?? 0
    rules.mustSkills = r.mustSkills || []
    rules.plusSkills = r.plusSkills || []
    ElMessage.success(r.note ? ('已按 JD 填入：' + r.note) : '已填入筛选条件，请确认后保存')
  } finally { parsing.value = false }
}

const addTag = (arr: string[], v: string) => { if (v.trim() && !arr.includes(v.trim())) arr.push(v.trim()) }

async function load() {
  loading.value = true
  try {
    const page: any = await listMyPositions(query)
    rows.value = page.records || []
    total.value = page.total || 0
  } finally { loading.value = false }
}

function openEdit(row?: any) {
  Object.assign(editForm, row ? { ...row } : { id: null, name: '', dept: '', salaryRange: '', location: '', jdDesc: '' })
  const r = row?.hardRules
  let parsed: any = {}
  try { parsed = typeof r === 'string' ? JSON.parse(r || '{}') : (r || {}) } catch { parsed = {} }
  Object.assign(rules, {
    minEducation: parsed.minEducation || '不限',
    minYears: parsed.minYears ?? 0,
    mustSkills: parsed.mustSkills || [],
    plusSkills: parsed.plusSkills || []
  })
  editVisible.value = true
}

async function save() {
  if (!editForm.name.trim()) return ElMessage.warning('请输入职位名称')
  const hardRules = {
    minEducation: rules.minEducation === '不限' ? null : rules.minEducation,
    minYears: rules.minYears || 0,
    mustSkills: rules.mustSkills,
    plusSkills: rules.plusSkills
  }
  const data = { ...editForm, hardRules }
  if (editForm.id) await updatePosition(editForm.id, data)
  else await savePosition(data)
  ElMessage.success('已保存')
  editVisible.value = false
  load()
}

async function toggle(row: any, v: any) {
  await updatePosition(row.id, { status: v ? 'OPEN' : 'CLOSED' })
  ElMessage.success(v ? '已上架' : '已下架')
  load()
}

async function remove(row: any) {
  await ElMessageBox.confirm('确认删除该职位？其收到的投递仍会保留。', '提示', { type: 'warning' })
  await deletePosition(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(load)
</script>

<style scoped>
.toolbar { display: flex; justify-content: flex-end; margin-bottom: 14px; }
.tags { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; }
.tip { font-size:12px; color:#94a3b8; }
</style>

