import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../lib/api.js'

// Teacher-owned grade book templates (structure only, no scores)
export const useGradeTemplates = (enabled = true) =>
  useQuery({ queryKey: ['teacher', 'grade-templates'], queryFn: () => api.get('/teacher/grade-templates').then((r) => r.data), enabled })

/** Mutation that refreshes every teacher query (grade book and templates) afterwards. */
function useTemplateMutation(fn) {
  const queryClient = useQueryClient()
  return useMutation({ mutationFn: fn, onSuccess: () => queryClient.invalidateQueries({ queryKey: ['teacher'] }) })
}

export const useSaveGradeTemplate = (classId) =>
  useTemplateMutation((templateName) => api.post(`/teacher/classes/${classId}/grade-templates`, { templateName }).then((r) => r.data))
export const useApplyGradeTemplate = (classId) =>
  useTemplateMutation((templateId) =>
    api.post(`/teacher/classes/${classId}/grade-components/from-template/${templateId}`).then((r) => r.data),
  )
export const useDeleteGradeTemplate = () => useTemplateMutation((templateId) => api.delete(`/teacher/grade-templates/${templateId}`))
