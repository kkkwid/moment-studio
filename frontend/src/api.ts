import axios, { AxiosError } from 'axios'
import type { InternalAxiosRequestConfig } from 'axios'

export type Status = 'PENDING' | 'APPROVED' | 'REJECTED' | 'SUSPENDED' | 'WITHDRAWN'
export type Role = 'ROLE_USER' | 'ROLE_ADMIN'
export type Account = {
  id: string
  loginId: string
  name: string
  email: string
  roles: Role[]
  status: Status
  passwordChangeRequired: boolean
  createdAt: string
  approvedAt: string | null
  lastLoginAt: string | null
}
export type Login = { accessToken: string; user: Account }
type Csrf = { csrfToken: string; termsVersion: string }
type ApiProblem = { code: string; message: string }

const options = { baseURL: '/api/v1', withCredentials: true, timeout: 15_000 }
const cookies = axios.create(options)
export const api = axios.create(options)
let session: Login | null = null
let generation = 0
let refreshing: Promise<Login | null> | null = null
const listeners = new Set<() => void>()

export function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => { listeners.delete(listener) }
}
export const getSession = () => session

function setSession(next: Login | null) {
  session = next
  listeners.forEach((listener) => listener())
}

async function withCookieLock<T>(job: () => Promise<T>): Promise<T> {
  return navigator.locks ? navigator.locks.request('moment-studio-auth', job) : job()
}

const channel = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('moment-studio-auth')
channel?.addEventListener('message', () => {
  generation++
  setSession(null)
  const inFlight = refreshing ?? Promise.resolve()
  void inFlight.catch(() => undefined).then(() => refreshSession()).catch(() => undefined)
})

async function csrfPost<T>(route: string, payload?: unknown | ((csrf: Csrf) => unknown)) {
  return withCookieLock(async () => {
    const { data } = await cookies.get<Csrf>('/auth/csrf')
    return cookies.post<T>(route, typeof payload === 'function' ? payload(data) : payload, {
      headers: { 'X-CSRF-TOKEN': data.csrfToken },
    })
  })
}

export function refreshSession(): Promise<Login | null> {
  if (refreshing) return refreshing
  const version = generation
  refreshing = csrfPost<Login>('/auth/refresh')
    .then(({ data }) => {
      if (generation !== version) return session
      setSession(data)
      return data
    })
    .catch((error: unknown) => {
      if (generation !== version) return session
      if (axios.isAxiosError(error) && error.response?.status === 401) {
        setSession(null)
        return null
      }
      throw error
    })
    .finally(() => { refreshing = null })
  return refreshing
}

export async function signIn(loginId: string, password: string) {
  const { data } = await csrfPost<Login>('/auth/login', { loginId, password })
  generation++
  setSession(data)
  channel?.postMessage('session-changed')
}

export async function signOut() {
  await csrfPost('/auth/logout')
  generation++
  setSession(null)
  channel?.postMessage('session-changed')
}

export type Signup = {
  loginId: string
  password: string
  passwordConfirmation: string
  name: string
  email: string
  termsAccepted: boolean
  privacyAccepted: boolean
}

export async function checkAvailability(type: 'loginId' | 'email', value: string) {
  return (await cookies.get<{ available: boolean }>('/auth/availability', { params: { type, value } })).data.available
}

export async function signUp(input: Signup) {
  const result = await csrfPost<{ message: string }>('/auth/signup', (csrf: Csrf) => ({
    ...input, termsVersion: csrf.termsVersion,
  }))
  return result.data
}

export async function changePassword(input: { currentPassword: string; newPassword: string; passwordConfirmation: string }) {
  await withCookieLock(() => api.patch('/users/me/password', input, { skipRefresh: true } as RequestConfig))
  generation++
  setSession(null)
  channel?.postMessage('session-changed')
}

export async function withdrawAccount(currentPassword: string) {
  await withCookieLock(() => api.post('/users/me/withdraw', { currentPassword }, { skipRefresh: true } as RequestConfig))
  generation++
  setSession(null)
  channel?.postMessage('session-changed')
}

type RequestConfig = InternalAxiosRequestConfig & { didRetry?: boolean; skipRefresh?: boolean; accountId?: string }

api.interceptors.request.use((config) => {
  const request = config as RequestConfig
  if (session) {
    request.accountId = session.user.id
    config.headers.set('Authorization', `Bearer ${session.accessToken}`)
  } else {
    config.headers.delete('Authorization')
  }
  return config
})

api.interceptors.response.use(undefined, async (error: AxiosError) => {
  const request = error.config as RequestConfig | undefined
  if (!request || request.didRetry || request.skipRefresh || error.response?.status !== 401
      || !session || request.accountId !== session.user.id) throw error
  request.didRetry = true
  const active = request.headers.get('Authorization') === `Bearer ${session.accessToken}`
    ? await refreshSession()
    : session
  if (!active || active.user.id !== request.accountId) throw error
  return api.request(request)
})

export function errorMessage(error: unknown) {
  return axios.isAxiosError<ApiProblem>(error)
    ? error.response?.data?.message || '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.'
    : '요청을 처리할 수 없습니다. 다시 시도해 주세요.'
}
