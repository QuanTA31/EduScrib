import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../lib/api.js'
import { useAuthStore } from '../../stores/authStore.js'

const get = (url, params) => api.get(`/student${url}`, { params }).then((r) => r.data)

export const useStudentOverview = () => useQuery({ queryKey: ['student', 'overview'], queryFn: () => get('/overview') })
export const useStudentClasses = () => useQuery({ queryKey: ['student', 'classes'], queryFn: () => get('/classes') })
export const useStudentSessions = (from, to) =>
  useQuery({ queryKey: ['student', 'sessions', from, to], queryFn: () => get('/sessions', { from, to }) })
export const useStudentGrades = () => useQuery({ queryKey: ['student', 'grades'], queryFn: () => get('/grades') })
export const useStudentInvoices = () => useQuery({ queryKey: ['student', 'invoices'], queryFn: () => get('/invoices') })
export const useStudentPackages = () => useQuery({ queryKey: ['student', 'packages'], queryFn: () => get('/packages') })
export const useStudentMaterials = () => useQuery({ queryKey: ['student', 'materials'], queryFn: () => get('/materials') })
export const useStudentReports = () => useQuery({ queryKey: ['student', 'reports'], queryFn: () => get('/monthly-reports') })
export const useMyJoinRequests = () => useQuery({ queryKey: ['student', 'join-requests'], queryFn: () => get('/join-requests') })
export const useStudentProfile = () => useQuery({ queryKey: ['student', 'profile'], queryFn: () => get('/profile') })
// PayOS link for an own invoice; caller redirects to checkoutUrl
export const useInvoicePayosCheckout = () =>
  useMutation({ mutationFn: (invoiceId) => api.post(`/student/invoices/${invoiceId}/payos-checkout`).then((r) => r.data) })

function useStudentMutation(fn) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['student'] }),
  })
}

// Own attendance marks (all teachers, optionally one class) with present/late/excused/absent counts
export const useStudentAttendance = (classId) =>
  useQuery({
    queryKey: ['student', 'attendance', classId ?? null],
    queryFn: () => get('/attendance', classId ? { classId } : {}),
    placeholderData: (prev) => prev,
  })
export const useStudentTuitionSummary = () => useQuery({ queryKey: ['student', 'tuition-summary'], queryFn: () => get('/tuition/summary') })
export const useMyAbsenceRequests = () => useQuery({ queryKey: ['student', 'absence-requests'], queryFn: () => get('/absence-requests') })
export const useRequestAbsence = () =>
  useStudentMutation(({ sessionId, reason }) => api.post(`/student/sessions/${sessionId}/absence-requests`, { reason }).then((r) => r.data))
export const useCancelAbsence = () => useStudentMutation((id) => api.post(`/student/absence-requests/${id}/cancel`).then((r) => r.data))

export const useJoinClass = () => useStudentMutation((joinCode) => api.post('/student/join-requests', { joinCode }).then((r) => r.data))
export const useClaimProfile = () => useStudentMutation((code) => api.post('/student/claim-profile', { code }).then((r) => r.data))

export function useUpdateStudentProfile() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body) => api.put('/student/profile', body).then((r) => r.data),
    onSuccess: (profile) => {
      queryClient.invalidateQueries({ queryKey: ['student'] })
      const { user, setUser } = useAuthStore.getState()
      setUser({ ...user, displayName: profile.displayName })
    },
  })
}
