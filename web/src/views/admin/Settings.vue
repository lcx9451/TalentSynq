<template>
  <div class="page" v-loading="loading">
    <div class="page-header">
      <div><div class="ph-title">系统设置</div><div class="ph-desc">运行参数集中管理，保存后即时生效（无需重启）</div></div>
      <div class="ph-actions">
        <el-button type="primary" :loading="saving" @click="save"><el-icon><Check /></el-icon>&nbsp;保存全部</el-button>
        <el-button @click="load">重置加载</el-button>
      </div>
    </div>

    <el-row :gutter="16">
      <!-- AI 服务配额 -->
      <el-col :span="12">
        <el-card>
          <template #header><div class="sec-head"><el-icon class="sec-icon" style="color:#2563eb"><MagicStick /></el-icon>AI 服务配额（防刷护盾）</div></template>
          <el-form label-width="170px" label-position="left">
            <el-form-item label="求职者每日上限">
              <el-input-number v-model="form['ai.quota.candidate']" :min="1" :max="1000" />
              <span class="unit">次 / 天</span>
            </el-form-item>
            <el-form-item label="HR 每日上限">
              <el-input-number v-model="form['ai.quota.hr']" :min="1" :max="2000" />
              <span class="unit">次 / 天</span>
            </el-form-item>
            <el-form-item label="管理员每日上限">
              <el-input-number v-model="form['ai.quota.admin']" :min="1" :max="5000" />
              <span class="unit">次 / 天</span>
            </el-form-item>
            <el-alert type="info" :closable="false" title="配额按角色独立计数，Redis 按日滚动"
              description="每次 AI 调用（解析/优化/评分/评语/面试问答/报告）都计入当日额度，超出后当日拒绝并提示。" />
          </el-form>
        </el-card>
      </el-col>

      <!-- 面试参数 -->
      <el-col :span="12">
        <el-card>
          <template #header><div class="sec-head"><el-icon class="sec-icon" style="color:#ea580c"><VideoCamera /></el-icon>面试参数</div></template>
          <el-form label-width="170px" label-position="left">
            <el-form-item label="单场最大轮数">
              <el-input-number v-model="form['interview.max_rounds']" :min="1" :max="10" />
              <span class="unit">问 / 场</span>
            </el-form-item>
            <el-form-item label="上下文窗口">
              <el-input-number v-model="form['interview.context_rounds']" :min="1" :max="20" />
              <span class="unit">轮</span>
              <el-tooltip content="追问时带最近几轮问答原文。实测同一场面试第 5 轮输入 token：窗口 5 = 572，窗口 1 = 304；窗口越小越省，但模型看不到历史会重复提问" placement="top">
                <el-icon style="margin-left:6px;cursor:help;color:#94a3b8"><QuestionFilled /></el-icon>
              </el-tooltip>
            </el-form-item>
            <el-form-item label="早期轮次摘要">
              <el-switch v-model="digestEnabled" active-text="压缩" inactive-text="丢弃" />
              <el-tooltip content="窗口外的轮次压成一段「已考察过的点」清单（≤160 字）随 prompt 带上，既提醒模型别重复问，又比保留原文省 token。关掉则直接丢弃" placement="top">
                <el-icon style="margin-left:6px;cursor:help;color:#94a3b8"><QuestionFilled /></el-icon>
              </el-tooltip>
            </el-form-item>
            <el-form-item label="面试录像">
              <el-switch v-model="videoEnabled" active-text="开启" inactive-text="关闭" />
            </el-form-item>
            <el-alert type="warning" :closable="false" title="录像关闭后"
              description="新面试不再上传录像文件（已有录像保留），面试间仍正常开启摄像头供候选人自视。" />
          </el-form>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="16" style="margin-top:16px">
      <!-- 大模型跳转提示 -->
      <el-col :span="12">
        <el-card>
          <template #header><div class="sec-head"><el-icon class="sec-icon" style="color:#7c3aed"><Cpu /></el-icon>大模型接入</div></template>
          <p class="sec-desc">供应商 API Key、模型选择、Mock 切换等在「大模型配置」页管理：</p>
          <el-button type="primary" plain @click="$router.push('/admin/llm')">前往大模型配置 →</el-button>
        </el-card>
      </el-col>
      <!-- 安全提示 -->
      <el-col :span="12">
        <el-card>
          <template #header><div class="sec-head"><el-icon class="sec-icon" style="color:#16a34a"><Lock /></el-icon>安全</div></template>
          <p class="sec-desc">JWT 签名密钥支持环境变量 <code>ZHIDA_JWT_SECRET</code> 覆盖（生产环境必改）；API Key 在「大模型配置」中脱敏显示。</p>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { listSettings, saveSettings } from '@/api/admin'

const loading = ref(false)
const saving = ref(false)
const form = reactive<Record<string, any>>({
  'ai.quota.candidate': 50,
  'ai.quota.hr': 100,
  'ai.quota.admin': 200,
  'interview.max_rounds': 5,
  'interview.context_rounds': 5,
  'interview.context_digest': 1,
  'interview.allow_video': 1
})
const digestEnabled = computed({
  get: () => form['interview.context_digest'] === 1 || form['interview.context_digest'] === '1',
  set: (v: boolean) => { form['interview.context_digest'] = v ? 1 : 0 }
})
const videoEnabled = computed({
  get: () => form['interview.allow_video'] === 1 || form['interview.allow_video'] === '1',
  set: (v: boolean) => { form['interview.allow_video'] = v ? 1 : 0 }
})

async function load() {
  loading.value = true
  try {
    const list: any[] = (await listSettings()) || []
    for (const item of list) {
      if (item.configKey in form) {
        const v = Number(item.configValue)
        form[item.configKey] = Number.isNaN(v) ? item.configValue : v
      }
    }
  } finally { loading.value = false }
}

async function save() {
  saving.value = true
  try {
    const payload: Record<string, string> = {}
    for (const k of Object.keys(form)) payload[k] = String(form[k])
    await saveSettings(payload)
    ElMessage.success('已保存，即时生效')
  } finally { saving.value = false }
}

onMounted(load)
</script>

<style scoped>
.sec-head { display: flex; align-items: center; gap: 8px; font-weight: 600; }
.sec-icon { font-size: 17px; }
.unit { color: var(--zhida-text-3); font-size: 13px; margin-left: 10px; }
.sec-desc { color: var(--zhida-text-2); font-size: 13px; line-height: 1.7; margin: 0 0 12px; }
.sec-desc code { background: var(--zhida-bg); padding: 1px 6px; border-radius: 4px; font-size: 12px; }
</style>
