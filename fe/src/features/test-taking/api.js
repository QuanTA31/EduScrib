import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../lib/api.js'

// Public endpoints: the link token / attempt token is the credential (no login needed)
export const useTestEntry = (linkToken) =>
  useQuery({ queryKey: ['test-entry', linkToken], queryFn: () => api.get(`/public/tests/${linkToken}`).then((r) => r.data), retry: false })

export const useStartByLink = (linkToken) =>
  useMutation({ mutationFn: (body) => api.post(`/public/tests/${linkToken}/start`, body).then((r) => r.data) })

export const useAttemptSession = (attemptToken) =>
  useQuery({
    queryKey: ['attempt-session', attemptToken],
    queryFn: () => api.get(`/public/attempts/${attemptToken}`).then((r) => r.data),
    enabled: !!attemptToken,
    retry: false,
    refetchOnWindowFocus: false,
  })

export const saveAnswer = (attemptToken, body) => api.put(`/public/attempts/${attemptToken}/answers`, body)

export function useSubmitAttempt(attemptToken) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => api.post(`/public/attempts/${attemptToken}/submit`).then((r) => r.data),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['student', 'tests'] }),
  })
}

export const useAttemptResult = (attemptToken, enabled) =>
  useQuery({
    queryKey: ['attempt-result', attemptToken],
    queryFn: () => api.get(`/public/attempts/${attemptToken}/result`).then((r) => r.data),
    enabled: !!attemptToken && enabled,
    retry: false,
  })

// Logged-in students
export const useStudentTests = (options = {}) =>
  useQuery({ queryKey: ['student', 'tests'], queryFn: () => api.get('/student/tests').then((r) => r.data), ...options })
export function useStartStudentTest() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (testId) => api.post(`/student/tests/${testId}/start`).then((r) => r.data),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['student', 'tests'] }),
  })
}
export const useStudentAttemptResult = (attemptId) =>
  useQuery({
    queryKey: ['student', 'attempt-result', attemptId],
    queryFn: () => api.get(`/student/test-attempts/${attemptId}/result`).then((r) => r.data),
    enabled: !!attemptId,
  })

/** The attempt token lives only in this browser tab session (never in the URL). */
export const attemptStore = {
  key: (scope) => `eduscrib.attempt.${scope}`,
  get: (scope) => {
    try {
      return sessionStorage.getItem(attemptStore.key(scope))
    } catch {
      return null
    }
  },
  set: (scope, token) => {
    try {
      sessionStorage.setItem(attemptStore.key(scope), token)
    } catch {
      // private mode: the attempt still works until the page is closed
    }
  },
  clear: (scope) => {
    try {
      sessionStorage.removeItem(attemptStore.key(scope))
    } catch {
      // ignore
    }
  },
}
