import { useQuery } from '@tanstack/react-query'
import { api } from '../../lib/api.js'

// History of changes to the teacher's own data (append-only audit log). params: { category, classId, page, size }
export const useTeacherAuditLogs = (params) =>
  useQuery({
    queryKey: ['teacher', 'audit-logs', params],
    queryFn: () => api.get('/teacher/audit-logs', { params }).then((r) => r.data),
    placeholderData: (prev) => prev,
  })
