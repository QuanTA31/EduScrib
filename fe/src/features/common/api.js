import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../lib/api.js'

const get = (url, params) => api.get(url, { params }).then((r) => r.data)

export function useNotifications(enabled = true) {
  return useQuery({ queryKey: ['notifications'], queryFn: () => get('/notifications'), enabled, refetchInterval: 60_000 })
}

export function useUnreadCount(enabled = true) {
  return useQuery({
    queryKey: ['notifications', 'unread'],
    queryFn: () => get('/notifications/unread-count'),
    enabled,
    refetchInterval: 60_000,
  })
}

export function useMarkAllRead() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => api.post('/notifications/read-all'),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['notifications'] }),
  })
}

export function useMarkRead() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id) => api.post(`/notifications/${id}/read`),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['notifications'] }),
  })
}

export function useMyFeedback() {
  return useQuery({ queryKey: ['feedback', 'mine'], queryFn: () => get('/feedback/mine') })
}

export function useSubmitFeedback() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body) => api.post('/feedback', body).then((r) => r.data),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['feedback'] }),
  })
}

export function usePublicTeacher(slug) {
  return useQuery({
    queryKey: ['public', 'teacher', slug],
    queryFn: () => get(`/public/teachers/${slug}`),
    retry: (count, error) => error?.response?.status !== 404 && count < 1,
  })
}

export function useSubmitLead(slug) {
  return useMutation({ mutationFn: (body) => api.post(`/public/teachers/${slug}/leads`, body) })
}

export function usePublicPlans() {
  return useQuery({ queryKey: ['public', 'plans'], queryFn: () => get('/public/plans') })
}

export function usePublicStorageAddons() {
  return useQuery({ queryKey: ['public', 'storage-addons'], queryFn: () => get('/public/storage-addons') })
}
