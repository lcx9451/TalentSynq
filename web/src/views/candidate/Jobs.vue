<template>
  <div v-loading="loading">
    <div class="page-header"><div><div class="ph-title">职位广场</div><div class="ph-desc">浏览在招职位，一键投递你的专属简历</div></div></div>
    <div class="toolbar">
      <el-input v-model="keyword" placeholder="搜索职位关键词" style="width:260px" clearable @keyup.enter="load(1)" />
      <el-button type="primary" @click="load(1)">搜索</el-button>
    </div>
    <el-empty v-if="!rows.length && !loading" description="暂无在招职位" />
    <el-row :gutter="16">
      <el-col :span="8" v-for="j in rows" :key="j.id">
        <el-card class="jcard">
          <div class="jtop"><h3>{{ j.name }}</h3><el-tag size="small" type="success">{{ j.status === 'OPEN' ? '在招' : '已关闭' }}</el-tag></div>
          <p class="meta">{{ j.dept || '-' }} · {{ j.salaryRange || '薪资面议' }} · {{ j.location || '-' }}</p>
          <p class="hr" v-if="j.hrName || j.hrRealName">招聘HR：{{ j.hrName || j.hrRealName }}</p>
          <p class="jd">{{ j.jdDesc }}</p>
          <el-button type="primary" style="width:100%" @click="openApply(j)">立即投递</el-button>
        </el-card>
      </el-col>
    </el-row>
    <el-pagination style="margin-top:14px;justify-content:flex-end" background layout="total, prev, pager, next"
      :total="total" :page-size="query.pageSize" v-model:current-page="query.pageNum" @current-change="load()" />

    <el-dialog v-model="applyVisible" :title="'投递：' + curJob?.name" width="420px">
      <p style="margin:0 0 10px;color:#666">选择要投递的简历：</p>
      <el-empty v-if="!myResumes.length" description="还没有简历，请先到「我的简历」创建" :image-size="60" />
      <el-radio-group v-model="pickedResumeId" class="rlist">
        <el-radio v-for="r in myResumes" :key="r.id" :value="r.id" border style="width:100%;margin:0 0 8px">
          {{ r.title }}
        </el-radio>
      </el-radio-group>
      <template #footer><el-button @click="applyVisible = false">取消</el-button>
        <el-button type="primary" :disabled="!pickedResumeId" @click="doApply">投递</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { listJobs, applyJob } from '@/api/job'
import { listMyResumes } from '@/api/resume'

const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const keyword = ref('')
const query = reactive({ pageNum: 1, pageSize: 9 })
const applyVisible = ref(false)
const curJob = ref<any>(null)
const myResumes = ref<any[]>([])
const pickedResumeId = ref<number | null>(null)

async function load(p?: number) {
  if (p) query.pageNum = p
  loading.value = true
  try {
    const page: any = await listJobs({ ...query, keyword: keyword.value })
    rows.value = page.records || []
    total.value = page.total || 0
  } finally { loading.value = false }
}

async function openApply(j: any) {
  curJob.value = j
  pickedResumeId.value = null
  myResumes.value = (await listMyResumes()) || []
  applyVisible.value = true
}

async function doApply() {
  // 没选简历时后端也会校验，但前端先拦一下，避免一次无效请求
  if (pickedResumeId.value == null) return ElMessage.warning('请选择要投递的简历')
  await applyJob(curJob.value.id, { resumeId: pickedResumeId.value })
  ElMessage.success('已投递，可在「我的投递」查看进展')
  applyVisible.value = false
}

onMounted(() => load())
</script>

<style scoped>
.toolbar { display: flex; gap: 10px; margin-bottom: 16px; }
.jcard { margin-bottom: 16px; }
.jtop { display: flex; justify-content: space-between; align-items: center; }
.jtop h3 { margin: 0; }
.meta { color: #e6a23c; font-size: 13px; margin: 8px 0 4px; }
.hr { color: #999; font-size: 12px; margin: 0 0 4px; }
.jd { color: #666; font-size: 13px; height: 60px; overflow: hidden; text-overflow: ellipsis; display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical; }
.rlist { display: flex; flex-direction: column; }
</style>
