import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../lib/api.js'

// Class-wide tuition discounts (applied to invoices created afterwards for every student of the class)
export const useClassDiscounts = (classId) =>
  useQuery({
    queryKey: ['teacher', 'class-discounts', classId],
    queryFn: () => api.get(`/teacher/classes/${classId}/discounts`).then((r) => r.data),
  })

/** Mutation that refreshes the class's discounts afterwards. */
function useClassDiscountMutation(classId, fn) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['teacher', 'class-discounts', classId] }),
  })
}

export const useAddClassDiscount = (classId) =>
  useClassDiscountMutation(classId, (body) => api.post(`/teacher/classes/${classId}/discounts`, body).then((r) => r.data))
export const useRemoveClassDiscount = (classId) => useClassDiscountMutation(classId, (id) => api.delete(`/teacher/class-discounts/${id}`))
