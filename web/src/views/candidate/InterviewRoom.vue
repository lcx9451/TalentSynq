<template>
  <div class="room" :class="{ immersive: true }">
    <!-- 顶栏：方向 + 进度步进 + 计时 -->
    <div class="topbar">
      <div class="tb-left">
        <span class="tb-title">{{ session?.direction || '通用面试' }}</span>
        <el-tooltip v-if="resumeTitle" :content="'本次面试围绕《' + resumeTitle + '》里的项目与技能提问'" placement="bottom">
          <span class="resume-chip"><el-icon><Document /></el-icon>&nbsp;按简历追问</span>
        </el-tooltip>
        <span v-if="recording" class="rec"><span class="rec-dot"></span>REC</span>
        <span v-else-if="noCam" class="rec nocam">无录像</span>
      </div>
      <div class="tb-steps">
        <div v-for="n in (session?.maxRounds || 5)" :key="n" class="step"
             :class="{ done: n < (current.seq || 1), cur: n === (current.seq || 1) }">
          <span class="s-dot"></span><span class="s-label">第{{ n }}问</span>
        </div>
      </div>
      <div class="tb-right"><el-icon><Timer /></el-icon>&nbsp;{{ fmtTime(totalSec) }}</div>
    </div>

    <!-- 主区：AI 面试官 + 我的画面 -->
    <div class="stage">
      <div class="ai-tile">
        <div class="ai-ring" :class="{ thinking: thinking }">
          <div class="ai-avatar">🤖</div>
        </div>
        <div class="ai-name">AI 面试官 <span class="ai-state">{{ aiState }}</span></div>
        <div class="ai-wave" v-if="thinking"><i></i><i></i><i></i><i></i><i></i></div>
      </div>
      <div class="me-tile" :class="{ pip: true }">
        <video ref="videoRef" muted autoplay playsinline />
        <div class="me-label"><el-icon><User /></el-icon>&nbsp;{{ session ? '我' : '' }}</div>
        <div class="me-mute" v-if="mutedByAsr"><el-icon><Microphone /></el-icon></div>
      </div>
    </div>

    <!-- 底部面板：题目 + 作答 -->
    <div class="panel" v-loading="loading">
      <div class="q-row">
        <div class="q-badge">{{ current.seq }}</div>
        <div class="q-body">
          <div class="q-tags">
            <el-tag size="small" effect="dark" round class="src-tag">{{ current.source === 'BANK' ? '经典题库' : 'AI 追问' }}</el-tag>
            <span class="q-hint">语音提问中，也可直接阅读作答</span>
            <div style="flex:1"></div>
            <el-button size="small" text class="ghost-btn" @click="speak(current.question)"><el-icon><VideoPlay /></el-icon>&nbsp;重听题目</el-button>
          </div>
          <p class="question">{{ current.question }}</p>
        </div>
      </div>

      <div class="answer-box">
        <el-input v-model="answerText" type="textarea" :rows="4" resize="none"
                  placeholder="结构化作答：先给结论，再展开要点，最后总结。可直接打字或点击右侧语音输入…" />
        <div class="a-tools">
          <span class="char-count">{{ answerText.length }} 字</span>
          <div style="flex:1"></div>
          <el-button :type="listening ? 'danger' : 'default'" size="small" :disabled="!asrSupported" class="mic-btn"
                     :class="{ pulsing: listening }" @click="toggleListen">
            <el-icon><Microphone /></el-icon>&nbsp;{{ listening ? '聆听中…点击结束' : '语音输入' }}
          </el-button>
          <el-button type="danger" size="small" plain @click="endEarly">结束面试</el-button>
          <el-button type="primary" size="small" :loading="submitting" class="submit-btn" @click="submit">提交回答</el-button>
        </div>
        <div v-if="!asrSupported" class="asr-warn">当前浏览器不支持语音识别，请使用 Chrome/Edge 或直接打字作答</div>
      </div>

      <!-- AI 点评 -->
      <transition name="fb-in">
        <div v-if="feedback" class="fb-card">
          <div class="fb-head"><span class="fb-avatar">AI</span><b>面试官点评</b></div>
          <p class="fb-text">{{ feedback }}</p>
        </div>
      </transition>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import { getSession, answerQuestionStream, finishSession } from '@/api/interview'
import { pollTask, taskIdOf } from '@/api/common'

const route = useRoute()
const router = useRouter()
const id = route.params.id as string

const loading = ref(true)
const session = ref<any>(null)
const resumeTitle = ref('')
const current = ref<any>({ seq: 1, question: '', source: 'BANK' })
const answerText = ref('')
const feedback = ref('')
const submitting = ref(false)
const aiState = ref('准备中')
const thinking = computed(() => submitting.value || aiState.value.includes('思考'))
const duration = ref(0)
const totalSec = ref(0)
const finished = ref(false)
const recording = ref(false)
const noCam = ref(false)

const videoRef = ref<HTMLVideoElement>()
let stream: MediaStream | null = null
let recorder: MediaRecorder | null = null
const chunks: Blob[] = []
let recordStopped: Promise<Blob | null> = Promise.resolve(null)

let timer: any = null
let totalTimer: any = null
let recognition: any = null
const listening = ref(false)
const asrSupported = computed(() => !!(window as any).SpeechRecognition || !!(window as any).webkitSpeechRecognition)
const mutedByAsr = ref(false)

function fmtTime(s: number) {
  const m = Math.floor(s / 60), ss = s % 60
  return String(m).padStart(2, '0') + ':' + String(ss).padStart(2, '0')
}

function speak(text: string) {
  if (!text || !('speechSynthesis' in window)) return
  window.speechSynthesis.cancel()
  const u = new SpeechSynthesisUtterance(text)
  u.lang = 'zh-CN'
  u.rate = 0.95
  window.speechSynthesis.speak(u)
}

async function setupCamera() {
  try {
    stream = await navigator.mediaDevices.getUserMedia({ video: { width: 640, height: 480 }, audio: true })
    if (videoRef.value) videoRef.value.srcObject = stream
    const mime = MediaRecorder.isTypeSupported('video/webm;codecs=vp9,opus') ? 'video/webm;codecs=vp9,opus' : 'video/webm'
    recorder = new MediaRecorder(stream, { mimeType: mime })
    recordStopped = new Promise<Blob | null>((resolve) => {
      if (!recorder) return resolve(null)
      recorder.ondataavailable = (e) => { if (e.data.size) chunks.push(e.data) }
      recorder.onstop = () => resolve(chunks.length ? new Blob(chunks, { type: 'video/webm' }) : null)
    })
    recorder.start(1000)
    recording.value = true
    aiState.value = '面试进行中'
  } catch (e: any) {
    noCam.value = true
    ElMessage.warning('摄像头/麦克风不可用（' + (e?.message || '未授权') + '），将以无录像模式继续')
    aiState.value = '无录像模式'
  }
}

let stopPromise: Promise<Blob | null> | null = null
function stopRecorder(): Promise<Blob | null> {
  if (stopPromise) return stopPromise
  stopPromise = (async () => {
    try {
      if (recorder && recorder.state !== 'inactive') recorder.stop()
      return await recordStopped
    } catch {
      return null
    }
  })()
  return stopPromise
}

function startTimer() {
  clearInterval(timer)
  duration.value = 0
  timer = setInterval(() => duration.value++, 1000)
}

function toggleListen() {
  if (listening.value) { recognition?.stop(); listening.value = false; return }
  const SR = (window as any).SpeechRecognition || (window as any).webkitSpeechRecognition
  if (!SR) return
  recognition = new SR()
  recognition.lang = 'zh-CN'
  recognition.continuous = true
  recognition.interimResults = true
  recognition.onresult = (e: any) => {
    for (let i = e.resultIndex; i < e.results.length; i++) {
      if (e.results[i].isFinal) answerText.value += e.results[i][0].transcript
    }
  }
  recognition.onend = () => { listening.value = false }
  recognition.onerror = () => { listening.value = false }
  recognition.start()
  listening.value = true
}

async function submit() {
  if (!answerText.value.trim()) return ElMessage.warning('请先作答再提交')
  if (finished.value) return
  submitting.value = true
  aiState.value = '面试官思考中'
  feedback.value = '' // 上一题的点评先清掉，让流式内容从空白开始逐字出现
  try {
    // 走 SSE：点评边生成边显示；返回值和一次性接口一样（下一题 / 是否结束）
    const resp: any = await answerQuestionStream(
      id,
      { answerText: answerText.value.trim(), durationSec: duration.value, seq: current.value.seq },
      (text: string) => {
        feedback.value += text
      }
    )
    // 流式已经展示过完整点评，就用它；兜底才用 JSON 里的压缩版
    feedback.value = feedback.value || resp.feedback || ''
    if (resp.nextQuestion) {
      current.value = resp.nextQuestion
      answerText.value = ''
      startTimer()
      aiState.value = '听你作答'
      speak(resp.nextQuestion.question)
    } else {
      await finalize()
    }
  } catch (e: any) {
    ElMessage.error(e?.message || '提交失败，请重试')
    aiState.value = '听你作答'
  } finally {
    submitting.value = false
  }
}

async function endEarly() {
  await ElMessageBox.confirm('确认提前结束面试？结束后 AI 将生成评估报告。', '结束面试', { type: 'warning' })
  await finalize()
}

async function finalize() {
  if (finished.value) return
  finished.value = true
  aiState.value = '生成评估报告中'
  recognition?.abort()
  clearInterval(timer)
  clearInterval(totalTimer)
  const blob = await stopRecorder()
  releaseMedia()
  let taskId: number | string | null = null
  if (blob) {
    const fd = new FormData()
    fd.append('file', blob, 'interview.webm')
    taskId = taskIdOf(await finishSession(id, fd))
  } else {
    taskId = taskIdOf(await finishSession(id))
  }
  ElNotification.success({ title: '面试已结束', message: 'AI 正在生成评估报告，完成后自动跳转' })
  router.push('/candidate/interviews/' + id + '/report' + (taskId ? '?taskId=' + taskId : ''))
}

function releaseMedia() {
  try { recorder && recorder.state !== 'inactive' && recorder.stop() } catch {}
  stream?.getTracks().forEach((t) => t.stop())
  stream = null
  if (videoRef.value) videoRef.value.srcObject = null
}

onMounted(async () => {
  try {
    const detail: any = await getSession(id)
    session.value = detail.session || detail
    resumeTitle.value = detail.resumeTitle || ''
    const qaList: any[] = detail.qas || detail.qaList || []
    if (session.value?.status !== 'ONGOING') {
      ElMessage.warning('该面试已结束')
      router.replace('/candidate/interviews/' + id + '/report')
      return
    }
    const unanswered = qaList.filter((q: any) => !q.answerText)
    current.value = unanswered[0] || { seq: (qaList.length || 0) + 1, question: detail.firstQuestion?.question || '', source: 'BANK' }
    totalTimer = setInterval(() => totalSec.value++, 1000)
    await setupCamera()
    startTimer()
    speak(current.value.question)
  } finally { loading.value = false }
})

onUnmounted(() => {
  clearInterval(timer)
  clearInterval(totalTimer)
  window.speechSynthesis?.cancel()
  recognition?.abort()
  releaseMedia()
})
</script>

<style scoped>
.room {
  min-height: calc(100vh - 104px);
  background: linear-gradient(160deg, #0b1220 0%, #101828 55%, #14213d 100%);
  border-radius: var(--zhida-radius);
  padding: 18px 22px 22px;
  display: flex; flex-direction: column; gap: 14px;
  color: #e6eaf0;
}

/* ---------- 顶栏 ---------- */
.topbar { display: flex; align-items: center; gap: 18px; }
.tb-title { font-weight: 700; font-size: 16px; letter-spacing: .5px; }
.rec { display: inline-flex; align-items: center; gap: 5px; color: #ff6b6b; font-size: 12px; font-weight: 700; letter-spacing: 1px; }
.rec-dot { width: 8px; height: 8px; border-radius: 50%; background: #ff4d4f; animation: blink 1.1s infinite; }
.rec.nocam { color: #94a3b8; }
.resume-chip {
  display: inline-flex; align-items: center;
  color: #7c3aed; background: rgba(124, 58, 237, .12);
  border-radius: 12px; font-size: 12px; padding: 2px 10px; cursor: help;
}
@keyframes blink { 0%,100% { opacity: 1; } 50% { opacity: .25; } }
.tb-steps { flex: 1; display: flex; justify-content: center; gap: 6px; }
.step { display: flex; align-items: center; gap: 5px; padding: 3px 10px; border-radius: 20px; background: rgba(255,255,255,.05); }
.s-dot { width: 8px; height: 8px; border-radius: 50%; background: #475569; }
.step.done .s-dot { background: #16a34a; }
.step.cur { background: rgba(37, 99, 235, .35); }
.step.cur .s-dot { background: #60a5fa; box-shadow: 0 0 0 3px rgba(96,165,250,.25); animation: blink 1.4s infinite; }
.s-label { font-size: 12px; color: #94a3b8; }
.step.cur .s-label { color: #dbeafe; }
.tb-right { display: flex; align-items: center; gap: 5px; font-variant-numeric: tabular-nums; font-size: 15px; font-weight: 600; color: #dbeafe; }

/* ---------- 舞台 ---------- */
.stage { display: flex; gap: 14px; }
.ai-tile {
  flex: 1; min-height: 300px; border-radius: 14px; position: relative;
  background: radial-gradient(circle at 50% 35%, #1d2a44 0%, #131c30 65%);
  border: 1px solid rgba(96,165,250,.15);
  display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 14px;
}
.ai-ring {
  width: 128px; height: 128px; border-radius: 50%;
  background: linear-gradient(135deg, #1d2937, #0f172a);
  border: 2px solid rgba(96,165,250,.35);
  display: flex; align-items: center; justify-content: center;
  box-shadow: 0 0 40px rgba(59,130,246,.18);
}
.ai-ring.thinking { animation: ringPulse 1.6s infinite; }
@keyframes ringPulse {
  0%,100% { box-shadow: 0 0 30px rgba(59,130,246,.15); border-color: rgba(96,165,250,.35); }
  50% { box-shadow: 0 0 60px rgba(59,130,246,.4); border-color: rgba(96,165,250,.7); }
}
.ai-avatar { font-size: 62px; }
.ai-name { font-weight: 600; color: #e2e8f0; display: flex; align-items: center; gap: 9px; }
.ai-state { font-size: 12px; color: #93c5fd; background: rgba(59,130,246,.15); padding: 2px 10px; border-radius: 12px; }
.ai-wave { display: flex; gap: 4px; height: 16px; align-items: flex-end; }
.ai-wave i { width: 3px; background: #60a5fa; border-radius: 2px; animation: wave 1s infinite ease-in-out; }
.ai-wave i:nth-child(1) { height: 6px; animation-delay: 0s; }
.ai-wave i:nth-child(2) { height: 12px; animation-delay: .12s; }
.ai-wave i:nth-child(3) { height: 16px; animation-delay: .24s; }
.ai-wave i:nth-child(4) { height: 12px; animation-delay: .36s; }
.ai-wave i:nth-child(5) { height: 6px; animation-delay: .48s; }
@keyframes wave { 0%,100% { transform: scaleY(.5); } 50% { transform: scaleY(1.3); } }

.me-tile {
  width: 300px; min-height: 300px; border-radius: 14px; overflow: hidden;
  position: relative; background: #0a0f1c; border: 1px solid rgba(148,163,184,.15);
}
.me-tile video { width: 100%; height: 100%; object-fit: cover; transform: scaleX(-1); }
.me-label {
  position: absolute; bottom: 10px; left: 10px;
  display: flex; align-items: center; gap: 4px;
  background: rgba(0,0,0,.55); color: #e2e8f0;
  padding: 3px 12px; border-radius: 14px; font-size: 12px;
}
.me-mute {
  position: absolute; top: 10px; right: 10px;
  background: rgba(220,38,38,.85); color: #fff;
  width: 26px; height: 26px; border-radius: 50%;
  display: flex; align-items: center; justify-content: center;
}

/* ---------- 面板 ---------- */
.panel {
  background: rgba(255,255,255,.04);
  border: 1px solid rgba(148,163,184,.12);
  border-radius: 14px; padding: 16px 18px 18px;
}
.q-row { display: flex; gap: 14px; margin-bottom: 14px; }
.q-badge {
  width: 44px; height: 44px; border-radius: 12px; flex-shrink: 0;
  background: linear-gradient(135deg, #3b82f6, #1d4ed8);
  color: #fff; font-size: 20px; font-weight: 800;
  display: flex; align-items: center; justify-content: center;
  box-shadow: 0 2px 10px rgba(37,99,235,.5);
}
.q-body { flex: 1; }
.q-tags { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; }
.src-tag { background: rgba(59,130,246,.25) !important; border-color: transparent !important; }
.q-hint { color: #64748b; font-size: 12px; }
.ghost-btn { color: #94a3b8 !important; }
.ghost-btn:hover { color: #dbeafe !important; background: rgba(255,255,255,.06) !important; }
.question { font-size: 18px; font-weight: 600; line-height: 1.65; color: #f1f5f9; margin: 0; }

.answer-box :deep(.el-textarea__inner) {
  background: rgba(255,255,255,.06); border-color: rgba(148,163,184,.2);
  color: #e6eaf0; border-radius: 10px;
}
.answer-box :deep(.el-textarea__inner:focus) { border-color: #60a5fa; }
.a-tools { display: flex; align-items: center; gap: 10px; margin-top: 10px; }
.char-count { color: #64748b; font-size: 12px; font-variant-numeric: tabular-nums; }
.mic-btn.pulsing { animation: micPulse 1.2s infinite; }
@keyframes micPulse { 0%,100% { box-shadow: 0 0 0 0 rgba(239,68,68,.4); } 50% { box-shadow: 0 0 0 8px rgba(239,68,68,0); } }
.submit-btn { letter-spacing: 2px; padding-left: 22px; padding-right: 22px; }
.asr-warn { color: #fbbf24; font-size: 12px; margin-top: 8px; }

.fb-card {
  margin-top: 14px; border-radius: 12px; padding: 13px 16px;
  background: rgba(59,130,246,.1); border: 1px solid rgba(59,130,246,.25);
}
.fb-head { display: flex; align-items: center; gap: 9px; color: #93c5fd; font-size: 13px; margin-bottom: 6px; }
.fb-avatar {
  width: 24px; height: 24px; border-radius: 50%; font-size: 11px; font-weight: 700;
  background: linear-gradient(135deg, #3b82f6, #1d4ed8); color: #fff;
  display: flex; align-items: center; justify-content: center;
}
.fb-text { color: #cbd5e1; font-size: 14px; line-height: 1.7; margin: 0; white-space: pre-wrap; }
.fb-in-enter-active { transition: all .35s ease; }
.fb-in-from { opacity: 0; transform: translateY(8px); }
</style>
