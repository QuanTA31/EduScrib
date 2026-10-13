import { useMutation, useQuery } from '@tanstack/react-query'
import { useQueryClient } from '@tanstack/react-query'
import { api, refreshSession } from '../../lib/api.js'
import { useAuthStore } from '../../stores/authStore.js'

const startSession = (data) => {
  useAuthStore.getState().setSession({ accessToken: data.accessToken, user: data.user })
  return data
}

export function useLogin() {
  return useMutation({ mutationFn: (body) => api.post('/auth/login', body).then((r) => startSession(r.data)) })
}

export function useRegisterTeacher() {
  return useMutation({ mutationFn: (body) => api.post('/auth/register/teacher', body).then((r) => startSession(r.data)) })
}

export function useRegisterStudent() {
  return useMutation({ mutationFn: (body) => api.post('/auth/register/student', body).then((r) => startSession(r.data)) })
}

export function useLogout() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => api.post('/auth/logout'),
    onSettled: () => {
      useAuthStore.getState().clear()
      queryClient.clear()
    },
  })
}

export function useChangePassword() {
  return useMutation({
    mutationFn: (body) => api.post('/auth/change-password', body),
    // A fresh session drops the "must change password" claim; a failed refresh must not turn the change into an error
    onSuccess: () => refreshSession().catch(() => {}),
  })
}

export const useAuthConfig = () =>
  useQuery({ queryKey: ['auth-config'], queryFn: () => api.get('/auth/config').then((r) => r.data), staleTime: Infinity })

/** Google credential → session, or { signUpRequired, googleEmail, googleName } when no account exists yet. */
export function useGoogleLogin() {
  return useMutation({
    mutationFn: (body) => api.post('/auth/google', body).then((r) => (r.data.accessToken ? startSession(r.data) : r.data)),
  })
}

export function useVerifyTwoFactor() {
  return useMutation({ mutationFn: (body) => api.post('/auth/2fa/verify', body).then((r) => startSession(r.data)) })
}

export const useForgotPassword = () => useMutation({ mutationFn: (email) => api.post('/auth/forgot-password', { email }) })
export const useResetPassword = () => useMutation({ mutationFn: (body) => api.post('/auth/reset-password', body) })

export function useCompleteOnboarding() {
  return useMutation({
    mutationFn: (displayName) => api.post('/auth/onboarding', { displayName }).then((r) => r.data),
    onSuccess: (user) => useAuthStore.getState().setUser(user),
  })
}

// ----- account (any role) -----
export const useCalendarFeed = () =>
  useQuery({ queryKey: ['account', 'calendar-feed'], queryFn: () => api.get('/account/calendar-feed').then((r) => r.data) })
export function useRotateCalendarFeed() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => api.post('/account/calendar-feed').then((r) => r.data),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['account', 'calendar-feed'] }),
  })
}
export function useRevokeCalendarFeed() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => api.delete('/account/calendar-feed'),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['account', 'calendar-feed'] }),
  })
}

// ----- admin two-factor -----
export const useStartTwoFactorSetup = () => useMutation({ mutationFn: () => api.post('/auth/2fa/setup').then((r) => r.data) })
function useRefreshMe() {
  return async () => {
    const { data } = await api.get('/auth/me')
    useAuthStore.getState().setUser(data)
  }
}
export function useEnableTwoFactor() {
  // A fresh session drops the "2FA setup required" claim; swallow refresh errors so the one-time recovery codes still show
  return useMutation({
    mutationFn: (code) => api.post('/auth/2fa/enable', { code }).then((r) => r.data),
    onSuccess: () => refreshSession().catch(() => {}),
  })
}
export function useDisableTwoFactor() {
  const refreshMe = useRefreshMe()
  return useMutation({ mutationFn: (code) => api.post('/auth/2fa/disable', { code }), onSuccess: refreshMe })
}
