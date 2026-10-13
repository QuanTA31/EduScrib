import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../lib/api.js'

// Personal data deletion requests of the signed-in teacher/student (Decree 13/2023)
export const useMyDeletionRequests = () =>
  useQuery({ queryKey: ['account', 'deletion-requests'], queryFn: () => api.get('/account/deletion-requests').then((r) => r.data) })

/** Mutation that refreshes the user's requests afterwards. */
function useDeletionMutation(fn) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['account', 'deletion-requests'] })
      // Filing a request adds an acknowledgement notification for the sender
      queryClient.invalidateQueries({ queryKey: ['notifications'] })
    },
  })
}

export const useRequestDeletion = () =>
  useDeletionMutation((reason) => api.post('/account/deletion-requests', { reason }).then((r) => r.data))
export const useCancelDeletion = () => useDeletionMutation((id) => api.post(`/account/deletion-requests/${id}/cancel`).then((r) => r.data))
