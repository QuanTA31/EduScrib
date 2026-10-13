import { useMutation } from '@tanstack/react-query'
import { api } from '../../lib/api.js'

// Fills a report template without storing it; returns [{ name, rows: string[][], totalRows, totalColumns }] per sheet
export const usePreviewReport = () =>
  useMutation({ mutationFn: ({ id, ...body }) => api.post(`/teacher/report-templates/${id}/preview`, body).then((r) => r.data) })
