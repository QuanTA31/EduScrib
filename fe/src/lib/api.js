import axios from 'axios'
import { useAuthStore } from '../stores/authStore.js'

export const api = axios.create({ baseURL: '/api/v1', withCredentials: true })

api.interceptors.request.use((config) => {
  const token = useAuthStore.getState().accessToken
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

let refreshing = null

// 403 codes meaning "the session is restricted until a forced step is done" (access token claims pwd/tfa)
const RESTRICTED_SESSION_CODES = ['PASSWORD_CHANGE_REQUIRED', 'TWO_FACTOR_SETUP_REQUIRED']

// Single-flight refresh: concurrent 401s wait for the same refresh call
export function refreshSession() {
  if (!refreshing) {
    refreshing = axios
      .post('/api/v1/auth/refresh', null, { withCredentials: true })
      .then(({ data }) => {
        useAuthStore.getState().setSession({ accessToken: data.accessToken, user: data.user })
        return data
      })
      .finally(() => {
        refreshing = null
      })
  }
  return refreshing
}

api.interceptors.response.use(
  (response) => response,
  async (error) => {
    const original = error.config
    const isAuthCall = original?.url?.startsWith('/auth/')
    if (error.response?.status === 401 && !original._retried && !isAuthCall) {
      original._retried = true
      try {
        await refreshSession()
        return api(original)
      } catch {
        useAuthStore.getState().clear()
      }
    }
    if (error.response?.status === 403 && RESTRICTED_SESSION_CODES.includes(error.response.data?.code) && !original?._restricted) {
      // Reload the user from a fresh session so the route guards send them to the forced step (or lift a stale claim)
      if (original) original._restricted = true
      await refreshSession().catch(() => {})
    }
    return Promise.reject(error)
  },
)

/** Vietnamese message from a ProblemDetail error, with a fallback. */
export function errorMessage(error, fallback = 'Có lỗi xảy ra, vui lòng thử lại') {
  const data = error?.response?.data
  if (data?.fieldErrors) {
    const first = Object.values(data.fieldErrors)[0]
    if (first) return first
  }
  return data?.detail || fallback
}
