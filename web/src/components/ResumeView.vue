<template>
  <div class="resume-view">
    <div class="rv-header">
      <div class="rv-name">{{ baseInfo.name || '未命名' }}</div>
      <div class="rv-contact">
        <span>电话：{{ baseInfo.phone || '-' }}</span>
        <span>邮箱：{{ baseInfo.email || '-' }}</span>
        <span>求职意向：{{ baseInfo.intendedPosition || '-' }}</span>
      </div>
    </div>

    <div class="rv-section" v-if="summary">
      <div class="rv-section-title">个人优势</div>
      <p class="rv-summary">{{ summary }}</p>
    </div>

    <div class="rv-section" v-for="sec in sections" :key="sec.type" v-show="sec.list.length > 0">
      <div class="rv-section-title">{{ sec.label }}</div>
      <el-card v-for="(it, i) in sec.list" :key="i" class="rv-item" shadow="never">
        <div class="rv-item-head">
          <span class="rv-item-title">{{ mainLine(it) }}</span>
          <span class="rv-item-time">{{ dateRange(it) }}</span>
        </div>
        <div class="rv-item-sub" v-if="subLine(it)">{{ subLine(it) }}</div>
        <div class="rv-highlights" v-if="it.highlights">{{ it.highlights }}</div>
      </el-card>
    </div>

    <div class="rv-section" v-if="skillLabels.length > 0">
      <div class="rv-section-title">技能</div>
      <el-tag v-for="(s, i) in skillLabels" :key="i" class="rv-skill">{{ s }}</el-tag>
    </div>

    <el-empty
      v-if="!summary && !skillLabels.length && sections.every((s) => s.list.length === 0)"
      description="该简历暂无结构化内容"
      :image-size="80"
    />
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ resume?: any }>()

function safeParse(v: any): any {
  if (v == null) return null
  if (typeof v === 'object') return v
  if (typeof v === 'string') {
    try {
      const o = JSON.parse(v)
      return o && typeof o === 'object' ? o : null
    } catch {
      return null
    }
  }
  return null
}

const resumeData = computed<any>(() => props.resume || {})
const baseInfo = computed<any>(() => safeParse(resumeData.value.baseInfo) || {})
const summary = computed<string>(() => String(resumeData.value.summary || ''))

function itemsOf(type: string): any[] {
  const items = resumeData.value.items
  if (!Array.isArray(items)) return []
  return items
    .filter((it: any) => it && it.type === type)
    .map((it: any) => safeParse(it.content) || {})
}

const sections = computed(() => [
  { type: 'EDU', label: '教育经历', list: itemsOf('EDU') },
  { type: 'WORK', label: '工作经历', list: itemsOf('WORK') },
  { type: 'PROJECT', label: '项目经历', list: itemsOf('PROJECT') },
])

function mainLine(it: any) {
  if (it.school) return it.school
  if (it.company) return it.company
  if (it.name) return it.name
  return '-'
}

function subLine(it: any) {
  const parts: string[] = []
  if (it.major) parts.push('专业：' + it.major)
  if (it.degree) parts.push('学历：' + it.degree)
  if (it.title) parts.push('职位：' + it.title)
  if (it.role) parts.push('角色：' + it.role)
  return parts.join(' · ')
}

function dateRange(it: any) {
  const s = it.startDate || ''
  const e = it.endDate || ''
  if (!s && !e) return ''
  return (s || '?') + ' ~ ' + (e || '至今')
}

const skillLabels = computed<string[]>(() => {
  const skills = resumeData.value.skills
  if (!Array.isArray(skills)) return []
  return skills
    .map((s: any) => {
      if (typeof s === 'string') return s
      if (!s) return ''
      return [s.name, s.level].filter(Boolean).join('·')
    })
    .filter((s: any) => !!s)
})
</script>

<style scoped>
.resume-view {
  font-size: 14px;
  color: #303133;
}
.rv-header {
  border-bottom: 2px solid #409eff;
  padding-bottom: 12px;
  margin-bottom: 16px;
}
.rv-name {
  font-size: 20px;
  font-weight: bold;
}
.rv-contact {
  margin-top: 8px;
  display: flex;
  gap: 20px;
  color: #606266;
  flex-wrap: wrap;
}
.rv-section {
  margin-bottom: 18px;
}
.rv-section-title {
  font-size: 15px;
  font-weight: bold;
  border-left: 3px solid #409eff;
  padding-left: 8px;
  margin-bottom: 10px;
}
.rv-summary {
  white-space: pre-wrap;
  line-height: 1.7;
  margin: 0;
  color: #303133;
}
.rv-item {
  margin-bottom: 10px;
}
.rv-item-head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}
.rv-item-title {
  font-weight: bold;
}
.rv-item-time {
  color: #909399;
  flex-shrink: 0;
}
.rv-item-sub {
  color: #606266;
  margin-top: 4px;
}
.rv-highlights {
  white-space: pre-wrap;
  color: #606266;
  margin-top: 6px;
  line-height: 1.6;
}
.rv-skill {
  margin: 0 8px 8px 0;
}
</style>
