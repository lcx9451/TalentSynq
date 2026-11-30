<template>
<div class="page">
  <div class="page-header"><div><div class="ph-title">题库管理</div><div class="ph-desc">维护各岗位方向的面试题库</div></div></div>
<el-card>

    <div class="toolbar">
      <el-input v-model="query.positionTag" placeholder="岗位方向" style="width:160px" clearable />
      <el-select v-model="query.type" placeholder="题型" style="width:140px" clearable>
        <el-option v-for="(t, k) in typeText" :key="k" :value="k" :label="t" />
      </el-select>
      <el-button type="primary" @click="load">查询</el-button>
      <el-button type="success" @click="openEdit()">新增题目</el-button>
    </div>
    <el-table :data="rows" v-loading="loading">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="positionTag" label="方向" width="110" />
      <el-table-column label="题型" width="100"><template #default="{ row }">
        <el-tag>{{ typeText[row.type] || row.type }}</el-tag>
      </template></el-table-column>
      <el-table-column label="难度" width="150"><template #default="{ row }">
        <el-rate :model-value="row.difficulty" disabled />
      </template></el-table-column>
      <el-table-column prop="content" label="题干" show-overflow-tooltip />
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination style="margin-top:14px;justify-content:flex-end" background layout="total, prev, pager, next"
      :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />

    <el-dialog v-model="editVisible" :title="editForm.id ? '编辑题目' : '新增题目'" width="560px">
      <el-form label-width="90px">
        <el-form-item label="岗位方向"><el-input v-model="editForm.positionTag" placeholder="如：Java后端 / 前端 / 通用" /></el-form-item>
        <el-form-item label="题型"><el-select v-model="editForm.type">
          <el-option v-for="(t, k) in typeText" :key="k" :value="k" :label="t" />
        </el-select></el-form-item>
        <el-form-item label="难度"><el-input-number v-model="editForm.difficulty" :min="1" :max="5" /></el-form-item>
        <el-form-item label="题干"><el-input v-model="editForm.content" type="textarea" :rows="3" /></el-form-item>
        <el-form-item label="答案要点"><el-input v-model="editForm.answerPoints" type="textarea" :rows="3" /></el-form-item>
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
import { listQuestions, saveQuestion, updateQuestion, deleteQuestion } from '@/api/admin'

const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive<any>({ pageNum: 1, pageSize: 10, positionTag: '', type: '' })
const editVisible = ref(false)
const editForm = reactive<any>({})
const typeText: any = { TECH: '技术题', PROJECT: '项目题', BEHAVIOR: '行为题', SCENARIO: '场景题' }

async function load() {
  loading.value = true
  try {
    const page: any = await listQuestions(query)
    rows.value = page.records || []
    total.value = page.total || 0
  } finally { loading.value = false }
}

function openEdit(row?: any) {
  Object.assign(editForm, row ? { ...row } : { id: null, positionTag: '', type: 'TECH', difficulty: 3, content: '', answerPoints: '' })
  editVisible.value = true
}

async function save() {
  if (!editForm.content || !editForm.positionTag) return ElMessage.warning('方向与题干必填')
  if (editForm.id) await updateQuestion(editForm.id, editForm)
  else await saveQuestion(editForm)
  ElMessage.success('已保存')
  editVisible.value = false
  load()
}

async function remove(row: any) {
  await ElMessageBox.confirm('确认删除该题目？', '提示', { type: 'warning' })
  await deleteQuestion(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(load)
</script>

<style scoped>.toolbar { display: flex; gap: 10px; margin-bottom: 14px; }</style>
