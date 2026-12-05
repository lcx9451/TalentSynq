<template>
<div class="page">
  <div class="page-header"><div><div class="ph-title">大模型配置</div><div class="ph-desc">多供应商接入与即时切换</div></div></div>
<el-card>

    <el-alert type="info" :closable="false" style="margin-bottom:14px"
      title="未启用任何配置时，系统运行在 Mock 演示模式（返回预置样例数据）。填入 API Key 并启用后，所有 AI 功能即时切换到真实模型，无需重启。" />
    <div class="toolbar"><el-button type="success" @click="openEdit()">新增配置</el-button></div>
    <el-table :data="rows" v-loading="loading">
      <el-table-column prop="id" label="ID" width="60" />
      <el-table-column prop="provider" label="供应商" width="110" />
      <el-table-column prop="baseUrl" label="Base URL" show-overflow-tooltip />
      <el-table-column prop="model" label="模型" width="140" />
      <el-table-column prop="temperature" label="温度" width="70" />
      <el-table-column label="模式" width="90"><template #default="{ row }">
        <el-tag :type="row.mock === 1 ? 'info' : 'success'">{{ row.mock === 1 ? 'Mock' : '真实' }}</el-tag>
      </template></el-table-column>
      <el-table-column label="状态" width="90"><template #default="{ row }">
        <el-tag :type="row.enabled === 1 ? 'success' : 'info'">{{ row.enabled === 1 ? '已启用' : '未启用' }}</el-tag>
      </template></el-table-column>
      <el-table-column label="操作" width="260" fixed="right">
        <template #default="{ row }">
          <el-button link type="success" @click="enable(row)" :disabled="row.enabled === 1">启用</el-button>
          <el-button link type="warning" @click="disable(row)" :disabled="row.enabled !== 1">停用</el-button>
          <el-button link type="primary" @click="test(row)">测试</el-button>
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="editVisible" :title="editForm.id ? '编辑配置' : '新增配置'" width="560px">
      <el-form label-width="90px">
        <el-form-item label="供应商"><el-select v-model="editForm.provider">
          <el-option v-for="p in providers" :key="p.value" :value="p.value" :label="p.label" />
        </el-select></el-form-item>
        <el-form-item label="Base URL"><el-input v-model="editForm.baseUrl" placeholder="https://api.deepseek.com" /></el-form-item>
        <el-form-item label="API Key"><el-input v-model="editForm.apiKey" type="password" show-password
          :placeholder="editForm.maskedKey ? ('留空则不修改，当前：' + editForm.maskedKey) : 'sk-...'" /></el-form-item>
        <el-form-item label="模型名"><el-input v-model="editForm.model" placeholder="deepseek-chat" /></el-form-item>
        <el-form-item label="温度"><el-input-number v-model="editForm.temperature" :min="0" :max="2" :step="0.1" /></el-form-item>
        <el-form-item label="Mock模式"><el-switch v-model="editForm.mockBool" active-text="是" inactive-text="否" /></el-form-item>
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
import { listLlmConfigs, saveLlmConfig, updateLlmConfig, enableLlmConfig, disableLlmConfig, deleteLlmConfig, testLlmConfig } from '@/api/admin'

const rows = ref<any[]>([])
const loading = ref(false)
const editVisible = ref(false)
const editForm = reactive<any>({})
const providers = [
  { value: 'deepseek', label: 'DeepSeek' },
  { value: 'dashscope', label: '通义千问' },
  { value: 'zhipu', label: '智谱' },
  { value: 'moonshot', label: 'Kimi' },
  { value: 'ollama', label: 'Ollama(本地)' }
]

async function load() {
  loading.value = true
  try { rows.value = (await listLlmConfigs()) || [] } finally { loading.value = false }
}

function openEdit(row?: any) {
  // apiKey 不回填脱敏值：留空即表示"不修改"，避免把 **** 当成真实 Key 存回去
  Object.assign(editForm, row
    ? { ...row, apiKey: '', maskedKey: row.apiKey || '', mockBool: row.mock === 1 }
    : { id: null, provider: 'deepseek', baseUrl: 'https://api.deepseek.com', apiKey: '', maskedKey: '', model: 'deepseek-chat', temperature: 0.7, mockBool: true })
  editVisible.value = true
}

async function save() {
  const data = { provider: editForm.provider, baseUrl: editForm.baseUrl, apiKey: editForm.apiKey, model: editForm.model, temperature: editForm.temperature, mock: editForm.mockBool ? 1 : 0 }
  if (editForm.id) await updateLlmConfig(editForm.id, data)
  else await saveLlmConfig(data)
  ElMessage.success('已保存')
  editVisible.value = false
  load()
}

async function enable(row: any) {
  await ElMessageBox.confirm('启用后所有 AI 功能将即时切换到该模型，确认？', '启用配置', { type: 'warning' })
  await enableLlmConfig(row.id)
  ElMessage.success('已启用，即时生效')
  load()
}

async function disable(row: any) {
  await disableLlmConfig(row.id)
  ElMessage.success('已停用（全部停用时回到 Mock 模式）')
  load()
}

async function test(row: any) {
  const msg: any = await testLlmConfig(row.id)
  ElMessage.success(typeof msg === 'string' ? msg : '测试完成')
}

async function remove(row: any) {
  await ElMessageBox.confirm('确认删除该配置？', '提示', { type: 'warning' })
  await deleteLlmConfig(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(load)
</script>

<style scoped>
.toolbar { display: flex; gap: 10px; margin-bottom: 14px; justify-content: flex-end; }
</style>
