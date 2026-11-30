import http from './http'

export const login = (data: { username: string; password: string }) => http.post('/auth/login', data)
export const register = (data: any) => http.post('/auth/register', data)
export const me = () => http.get('/auth/me')
