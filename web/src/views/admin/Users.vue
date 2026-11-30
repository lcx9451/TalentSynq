<template>
<div class="page">
  <div class="page-header"><div><div class="ph-title">用户管理</div><div class="ph-desc">平台账号与角色管理</div></div></div>
<el-card>

    <div class="toolbar">
      <el-input v-model="keyword" placeholder="用户名/姓名搜索" style="width:220px" clearable @keyup.enter="load" />
      <el-select v-model="role" placeholder="角色" style="width:130px" clearable>
        <el-option value="CANDIDATE" label="求职者" /><el-option value="HR" label="HR" /><el-option value="ADMIN" label="管理员" />
      </el-select>
      <el-button type="primary" @click="load">查询</el-button>
    </div>
    <el-table :data="rows" v-loading="loading">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="username" label="用户名" />
      <el-table-column prop="realName" label="姓名" />
      <el-table-column label="角色" width="100"><template #default="{ row }">
        <el-tag :type="roleType(row.role)">{{ roleText(row.role) }}</el-tag>
      </template></el-table-column>
      <el-table-column prop="phone" label="手机号" />
      <el-table-column prop="email" label="邮箱" />
      <el-table-column label="状态" width="90"><template #default="{ row }">
        <el-switch :model-value="String(row.status) === '0'" @change="(v: any) => toggle(row, v)" />
      </template></el-table-column>
      <el-table-column prop="createTime" label="创建时间" width="170" />
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination style="margin-top:14px;justify-content:flex-end" background layout="total, prev, pager, next"
      :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load" />

    <el-dialog v-model="editVisible" title="编辑用户" width="480px">
      <el-form label-width="90px">
        <el-form-item label="真实姓名"><el-input v-model="editForm.realName" /></el-form-item>
        <el-form-item label="手机号"><el-input v-model="editForm.phone" /></el-form-item>
        <el-form-item label="邮箱"><el-input v-model="editForm.email" /></el-form-item>
        <el-form-item label="角色"><el-select v-model="editForm.role">
          <el-option value="CANDIDATE" label="求职者" /><el-option value="HR" label="HR" /><el-option value="ADMIN" label="管理员" />
        </el-select></el-form-item>
        <el-form-item label="重置密码"><el-input v-model="editForm.password" placeholder="留空表示不修改" /></el-form-item>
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
import { listUsers, updateUser, deleteUser } from '@/api/admin'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const keyword = ref('')
const role = ref('')
const query = reactive({ pageNum: 1, pageSize: 10 })
const editVisible = ref(false)
const editForm = reactive<any>({})

const roleText = (r: string) => ({ CANDIDATE: '求职者', HR: 'HR', ADMIN: '管理员' } as any)[r] || r
const roleType = (r: string) => ({ CANDIDATE: 'success', HR: 'warning', ADMIN: 'danger' } as any)[r] || 'info'

async function load() {
  loading.value = true
  try {
    const page: any = await listUsers({ ...query, keyword: keyword.value, role: role.value })
    rows.value = page.records || []
    total.value = page.total || 0
  } finally { loading.value = false }
}

function openEdit(row: any) {
  Object.assign(editForm, { id: row.id, realName: row.realName, phone: row.phone, email: row.email, role: row.role, password: '' })
  editVisible.value = true
}

async function save() {
  await updateUser(editForm.id, { realName: editForm.realName, phone: editForm.phone, email: editForm.email, role: editForm.role, password: editForm.password || undefined })
  ElMessage.success('已保存')
  editVisible.value = false
  load()
}

async function toggle(row: any, v: any) {
  // 约定：0=正常 1=停用
  await updateUser(row.id, { status: v ? 0 : 1 })
  ElMessage.success(v ? '已启用' : '已禁用')
  load()
}

async function remove(row: any) {
  if (row.id === auth.user?.id) return ElMessage.warning('不允许删除当前登录用户')
  await ElMessageBox.confirm('确认删除该用户？', '提示', { type: 'warning' })
  await deleteUser(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(load)
</script>

<style scoped>.toolbar { display: flex; gap: 10px; margin-bottom: 14px; }</style>
