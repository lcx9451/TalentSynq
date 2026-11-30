import { defineStore } from 'pinia'
import { login as apiLogin, me as apiMe } from '@/api/auth'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('zhida_token') || '',
    user: JSON.parse(localStorage.getItem('zhida_user') || 'null') as any
  }),
  getters: {
    role: (s) => s.user?.role || '',
    isLoggedIn: (s) => !!s.token
  },
  actions: {
    async login(data: { username: string; password: string }) {
      const resp: any = await apiLogin(data)
      this.token = resp.token
      this.user = resp.user
      localStorage.setItem('zhida_token', resp.token)
      localStorage.setItem('zhida_user', JSON.stringify(resp.user))
      return resp.user
    },
    async fetchMe() {
      this.user = await apiMe()
      localStorage.setItem('zhida_user', JSON.stringify(this.user))
    },
    logout() {
      this.token = ''
      this.user = null
      localStorage.removeItem('zhida_token')
      localStorage.removeItem('zhida_user')
      location.href = '/login'
    }
  }
})

export function homeOf(role: string) {
  if (role === 'HR') return '/hr/positions'
  if (role === 'ADMIN') return '/admin/dashboard'
  return '/candidate/resumes'
}
