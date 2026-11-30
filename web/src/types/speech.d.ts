// Web Speech API（SpeechRecognition）类型声明
// 浏览器尚未完全标准化，TS 内置 lib 对该 API 的覆盖不完整，这里按项目实际用到的成员声明
export {}

declare global {
  interface SpeechRecognitionAlternative {
    transcript: string
  }

  interface SpeechRecognitionResult {
    isFinal: boolean
    0: SpeechRecognitionAlternative
    length: number
  }

  interface SpeechRecognitionResultList {
    length: number
    [index: number]: SpeechRecognitionResult
  }

  interface SpeechRecognitionEvent {
    resultIndex: number
    results: SpeechRecognitionResultList
  }

  interface SpeechRecognition extends EventTarget {
    lang: string
    continuous: boolean
    interimResults: boolean
    onresult: ((e: SpeechRecognitionEvent) => void) | null
    onend: (() => void) | null
    onerror: ((e: any) => void) | null
    start(): void
    stop(): void
    abort(): void
  }

  interface Window {
    SpeechRecognition?: { new (): SpeechRecognition }
    webkitSpeechRecognition?: { new (): SpeechRecognition }
  }
}
