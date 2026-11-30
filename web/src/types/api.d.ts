export interface R { code: number; message: string; data: any }
export interface Task { id: number; type: string; bizId: number; status: 'PENDING' | 'RUNNING' | 'DONE' | 'FAILED'; result?: string; error?: string }
export interface UserVO { id?: number; username?: string; realName?: string; phone?: string; email?: string; role?: string; status?: number; createTime?: string }
export interface PageResult { total?: number; pages?: number; pageNum?: number; pageSize?: number; records?: any[] }
export interface Suggestion { module?: string; original?: string; optimized?: string; reason?: string }
export interface ScoreResult { total?: number; dimensions?: { name: string; score: number; comment?: string }[]; problems?: string[]; suggestions?: string[] }
export interface ResumeVO { id?: number; title?: string; baseInfo?: any; summary?: string; status?: string; items?: ItemVO[]; skills?: SkillVO[]; updateTime?: string }
export interface ItemVO { id?: number; type?: 'EDU' | 'WORK' | 'PROJECT'; sort?: number; content?: any }
export interface SkillVO { id?: number; name?: string; level?: string }
export interface PositionVO { id?: number; name?: string; dept?: string; jdDesc?: string; salaryRange?: string; location?: string; status?: string; hardRules?: any }
export interface FilterResult { verdict?: 'PASS' | 'REVIEW' | 'OUT'; eduPass?: boolean; yearsPass?: boolean; yearsTotal?: number; mustHits?: string[]; mustMiss?: string[]; plusHits?: string[]; hitRate?: number }
export interface ApplicationVO { id?: number; positionId?: number; resumeId?: number; source?: string; status?: string; filterResult?: FilterResult; aiComment?: string; hrRemark?: string; candidateName?: string; resumeTitle?: string; education?: string; years?: number; skills?: string[]; createTime?: string }
export interface SessionVO { id?: number; direction?: string; positionId?: number; positionName?: string; status?: string; maxRounds?: number; askedRounds?: number; hasReport?: boolean; createTime?: string }
export interface QaVO { id?: number; seq?: number; question?: string; questionSource?: string; answerText?: string; aiFeedback?: string; durationSec?: number }
export interface ReportVO { totalScore?: number; dims?: { name: string; score: number; comment?: string }[]; strengths?: string; weaknesses?: string; suggestions?: string }
export interface QuestionVO { id?: number; positionTag?: string; type?: string; difficulty?: number; content?: string; answerPoints?: string }
export interface LlmConfigVO { id?: number; provider?: string; baseUrl?: string; apiKey?: string; model?: string; temperature?: number; mock?: number; enabled?: number }

// 契约命名别名（与上方结构一致，两种名字均可导入）
export type SuggestionVO = Suggestion
export type ScoreResultVO = ScoreResult
