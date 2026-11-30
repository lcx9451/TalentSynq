<template>
  <div class="room">
    <div class="videos">
      <div class="vbox">
        <video ref="videoRef" muted autoplay playsinline />
        <div class="vlabel">你的画面</div>
      </div>
      <div class="vbox ai">
        <div class="avatar">🤖</div>
        <div class="vlabel">{{ aiState }}</div>
      </div>
    </div>

    <el-card class="qcard" v-loading="loading">
      <div class="qmeta">
        <el-tag size="small">{{ current.source === 'BANK' ? '题库' : 'AI生成' }}</el-tag>
        <span>第 {{ current.seq }} / {{ session?.maxRounds || 5 }} 问</span>
        <div style="flex:1"></div>
        <el-button size="small" @click="speak(current.question)">🔊 朗读题目</el-button>
        <el-button size="small" type="danger" plain @click="endEarly">结束面试</el-button>
      </div>
      <p class="question">{{ current.question }}</p>
      <el-input v-model="answerText" type="textarea" :rows="5" placeholder="请作答（可直接打字，或点击下方语音输入）" />
      <div class="ops">
        <el-button :type="listening ? 'danger' : 'success'" :disabled="!asrSupported" @click="toggleListen">
          {{ listening ? '● 聆听中，点击结束' : '🎤 语音输入' }}
        </el-button>
        <span v-if="!asrSupported" class="warn">当前浏览器不支持语音识别，请改用打字</span>
        <div style="flex:1"></div>
        <span class="timer">已用时 {{ duration }}s</span>
        <el-button type="primary" :loading="submitting" @click="submit">提交回答</el-button>
      </div>
      <el-alert v-if="feedback" type="info" :closable="false" style="margin-top:12px" title="AI 面试官点评" :description="feedback" />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import { getSession, answerQuestion, finishSession } from '@/api/interview'
import { pollTask } from '@/api/common'

const route = useRoute()
const router = useRouter()
const id = route.params.id as string

const loading = ref(true)
const session = ref<any>(null)
const current = ref<any>({ seq: 1, question: '', source: 'BANK' })
const answerText = ref('')
const feedback = ref('')
const submitting = ref(false)
const aiState = ref('准备中')
const duration = ref(0)
const finished = ref(false)

const videoRef = ref<HTMLVideoElement>()
let stream: MediaStream | null = null
let recorder: MediaRecorder | null = null
const chunks: Blob[] = []
// 录像收尾 promise：stopRecorder() 真正调用 recorder.stop() 后由 onstop resolve
let recordStopped: Promise<Blob | null> = Promise.resolve(null)

let timer: any = null
let recognition: any = null
const listening = ref(false)
const asrSupported = computed(() => !!(window as any).SpeechRecognition || !!(window as any).webkitSpeechRecognition)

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
    aiState.value = '面试中'
  } catch (e: any) {
    ElMessage.warning('摄像头/麦克风不可用（' + (e?.message || '未授权') + '），将以无录像模式继续')
    aiState.value = '无录像模式'
  }
}

// 停止录像并等待 blob；幂等，重复调用返回同一结果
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
  if (listening.value) { recognition?.stop(); return }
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
  if (!answerText.value.trim()) return ElMessage.warning('请先作答')
  if (finished.value) return
  submitting.value = true
  aiState.value = '面试官思考中'
  try {
    const resp: any = await answerQuestion(id, { answerText: answerText.value.trim(), durationSec: duration.value })
    feedback.value = resp.feedback || ''
    if (resp.nextQuestion) {
      current.value = resp.nextQuestion
      answerText.value = ''
      startTimer()
      aiState.value = '听你作答'
      speak(resp.nextQuestion.question)
    } else {
      await finalize()
    }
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
  aiState.value = '生成报告准备中'
  recognition?.abort()
  clearInterval(timer)
  // 先停止录像拿到 blob，再调收尾接口（multipart 可选文件）
  const blob = await stopRecorder()
  releaseMedia()
  let taskId: number | string | null = null
  if (blob) {
    const fd = new FormData()
    fd.append('file', blob, 'interview.webm')
    const resp: any = await finishSession(id, fd)
    taskId = resp?.taskId ?? null
  } else {
    const resp: any = await finishSession(id)
    taskId = resp?.taskId ?? null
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
    const qaList: any[] = detail.qaList || detail.qas || []
    if (session.value?.status !== 'ONGOING') {
      ElMessage.warning('该面试已结束')
      router.replace('/candidate/interviews/' + id + '/report')
      return
    }
    const unanswered = qaList.filter((q: any) => !q.answerText)
    current.value = unanswered[0] || { seq: (qaList.length || 0) + 1, question: detail.firstQuestion?.question || '', source: 'BANK' }
    await setupCamera()
    startTimer()
    speak(current.value.question)
  } finally { loading.value = false }
})

onUnmounted(() => {
  clearInterval(timer)
  window.speechSynthesis?.cancel()
  recognition?.abort()
  releaseMedia()
})
</script>

<style scoped>
.room { max-width: 1100px; margin: 0 auto; }
.videos { display: flex; gap: 16px; margin-bottom: 16px; }
.vbox { flex: 1; height: 300px; background: #000; border-radius: 10px; position: relative; overflow: hidden; }
.vbox video { width: 100%; height: 100%; object-fit: cover; }
.vbox.ai { background: linear-gradient(135deg, #1d2935, #409eff33); display: flex; align-items: center; justify-content: center; }
.avatar { font-size: 72px; }
.vlabel { position: absolute; bottom: 8px; left: 12px; color: #fff; background: #00000088; padding: 2px 10px; border-radius: 4px; font-size: 13px; }
.qmeta { display: flex; align-items: center; gap: 10px; margin-bottom: 10px; }
.question { font-size: 18px; font-weight: 600; line-height: 1.6; margin: 8px 0 16px; }
.ops { display: flex; align-items: center; gap: 12px; margin-top: 12px; }
.timer { color: #999; font-size: 13px; }
.warn { color: #e6a23c; font-size: 12px; }
</style>
