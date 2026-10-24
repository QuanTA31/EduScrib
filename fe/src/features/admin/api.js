import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../lib/api.js'

const get = (url, params) => api.get(`/admin${url}`, { params }).then((r) => r.data)

function useAdminMutation(fn) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['admin'] }),
  })
}

export const useAdminOverview = () => useQuery({ queryKey: ['admin', 'overview'], queryFn: () => get('/overview') })
export const useAdminUsers = (params) =>
  useQuery({ queryKey: ['admin', 'users', params], queryFn: () => get('/users', params), placeholderData: (prev) => prev })
export const useLockUser = () => useAdminMutation(({ id, locked }) => api.post(`/admin/users/${id}/lock`, null, { params: { locked } }))
export const useAdminUserDetail = (id) =>
  useQuery({ queryKey: ['admin', 'users', 'detail', id], queryFn: () => get(`/users/${id}`), enabled: id != null })
export const useForcePasswordChange = () => useAdminMutation((id) => api.post(`/admin/users/${id}/force-password-change`))
export const useRevokeSessions = () => useAdminMutation((id) => api.post(`/admin/users/${id}/revoke-sessions`).then((r) => r.data))
export const useUnlinkGoogle = () => useAdminMutation((id) => api.delete(`/admin/users/${id}/google`))
export const useSystemStats = () => useQuery({ queryKey: ['admin', 'system-stats'], queryFn: () => get('/system-stats') })
export const useAdminAuditLogs = (params) =>
  useQuery({ queryKey: ['admin', 'audit-logs', params], queryFn: () => get('/audit-logs', params), placeholderData: (prev) => prev })
export const useAdminFeedback = (params) =>
  useQuery({
    queryKey: ['admin', 'feedback', params],
    queryFn: () => get('/feedback', params),
    placeholderData: (prev) => prev,
  })
export const useFeedbackStats = () => useQuery({ queryKey: ['admin', 'feedback-stats'], queryFn: () => get('/feedback/stats') })
export const useMarkDuplicate = () =>
  useAdminMutation(({ id, originalId }) =>
    api.post(`/admin/feedback/${id}/duplicate-of`, null, { params: { originalId: originalId ?? undefined } }).then((r) => r.data),
  )
// ----- personal data deletion requests (Decree 13/2023) -----
export const useDeletionRequests = (includeClosed) =>
  useQuery({
    queryKey: ['admin', 'deletion-requests', includeClosed],
    queryFn: () => get('/deletion-requests', { includeClosed }),
    placeholderData: (prev) => prev,
  })
export const useStartDeletion = () => useAdminMutation((id) => api.post(`/admin/deletion-requests/${id}/start`).then((r) => r.data))
export const useRejectDeletion = () =>
  useAdminMutation(({ id, note }) => api.post(`/admin/deletion-requests/${id}/reject`, { note }).then((r) => r.data))
export const useCompleteDeletion = () =>
  useAdminMutation(({ id, note }) => api.post(`/admin/deletion-requests/${id}/complete`, { note }).then((r) => r.data))
export const useUpdateFeedback = () => useAdminMutation(({ id, ...body }) => api.put(`/admin/feedback/${id}`, body).then((r) => r.data))
export const useReplyFeedback = () =>
  useAdminMutation(({ id, content }) => api.post(`/admin/feedback/${id}/replies`, { content }).then((r) => r.data))
export const useAdminPlans = () => useQuery({ queryKey: ['admin', 'plans'], queryFn: () => get('/plans') })
export const useAddPlanPrice = () =>
  useAdminMutation(({ planCode, ...body }) => api.post(`/admin/plans/${planCode}/prices`, body).then((r) => r.data))
export const useUpdatePlanLimits = () =>
  useAdminMutation(({ planCode, limits }) => api.put(`/admin/plans/${planCode}/limits`, limits).then((r) => r.data))
export const useUpdatePlanFeatures = () =>
  useAdminMutation(({ planCode, features }) => api.put(`/admin/plans/${planCode}/features`, features).then((r) => r.data))
export const useAdminStorageAddons = () => useQuery({ queryKey: ['admin', 'storage-addons'], queryFn: () => get('/storage-addons') })
export const useCreateStorageAddon = () => useAdminMutation((body) => api.post('/admin/storage-addons', body).then((r) => r.data))
export const useUpdateStorageAddon = () =>
  useAdminMutation(({ id, ...body }) => api.put(`/admin/storage-addons/${id}`, body).then((r) => r.data))

// ----- inactive-account cleanup -----
export const useCleanupCases = (includeClosed) =>
  useQuery({
    queryKey: ['admin', 'cleanup', includeClosed],
    queryFn: () => get('/cleanup-cases', { includeClosed }),
    placeholderData: (prev) => prev,
  })
export const useCleanupPreview = (enabled) =>
  useQuery({ queryKey: ['admin', 'cleanup', 'preview'], queryFn: () => get('/cleanup-cases/preview'), enabled, staleTime: 0 })
export const useScanInactive = () => useAdminMutation(() => api.post('/admin/cleanup-cases/scan').then((r) => r.data))
export const useApproveCleanup = () => useAdminMutation((id) => api.post(`/admin/cleanup-cases/${id}/approve`).then((r) => r.data))
export const useKeepAccount = () =>
  useAdminMutation(({ id, reason }) => api.post(`/admin/cleanup-cases/${id}/keep`, { reason }).then((r) => r.data))
export const useRestoreAccount = () => useAdminMutation((id) => api.post(`/admin/cleanup-cases/${id}/restore`).then((r) => r.data))

// ----- subscription payments -----
// filters: { pendingOnly } or { status: PENDING|CONFIRMED|FAILED|REFUNDED, month: yyyy-MM-dd }
export const useSubscriptionPayments = (filters) =>
  useQuery({
    queryKey: ['admin', 'payments', filters],
    queryFn: () => get('/subscription-payments', filters),
    placeholderData: (prev) => prev,
  })
export const useConfirmPayment = () =>
  useAdminMutation(({ id, transactionReference }) =>
    api.post(`/admin/subscription-payments/${id}/confirm`, { transactionReference }).then((r) => r.data),
  )
export const useRejectPayment = () =>
  useAdminMutation(({ id, note }) => api.post(`/admin/subscription-payments/${id}/reject`, { note }).then((r) => r.data))
// Registers the system PayOS webhook URL with PayOS: { confirmed, webhookUrl, message } (refreshes the payment settings)
export const useConfirmSystemPayosWebhook = () => useAdminMutation(() => api.post('/admin/payos/confirm-webhook').then((r) => r.data))
// ----- payment settings: system PayOS account + receiving bank account (each write re-checks the admin password) -----
export const useSystemPayos = () => useQuery({ queryKey: ['admin', 'payos-system'], queryFn: () => get('/payos/system-account') })
// body: { clientId, apiKey, checksumKey, currentPassword }; verified with PayOS before saving
export const useConnectSystemPayos = () => useAdminMutation((body) => api.put('/admin/payos/system-account', body).then((r) => r.data))
export const useDisconnectSystemPayos = () =>
  useAdminMutation((currentPassword) => api.post('/admin/payos/system-account/disconnect', { currentPassword }).then((r) => r.data))
export const useBillingAccount = () => useQuery({ queryKey: ['admin', 'billing-account'], queryFn: () => get('/billing-account') })
// body: { bankBin, bankShortName, accountNumber, accountHolderName, currentPassword }
export const useSaveBillingAccount = () => useAdminMutation((body) => api.put('/admin/billing-account', body).then((r) => r.data))
export const useResetBillingAccount = () =>
  useAdminMutation((currentPassword) => api.post('/admin/billing-account/reset', { currentPassword }).then((r) => r.data))
