import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../lib/api.js'

const get = (url, params) => api.get(`/teacher${url}`, { params }).then((r) => r.data)
const send = (method, url, body, params) => api({ method, url: `/teacher${url}`, data: body, params }).then((r) => r.data)

// Mutation that refreshes the given query key prefixes on success
function useTeacherMutation(fn, invalidate) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: () => invalidate.forEach((key) => queryClient.invalidateQueries({ queryKey: key })),
  })
}

const ALL = [['teacher']]

// ----- dashboard, profile, plan -----
export const useDashboard = () => useQuery({ queryKey: ['teacher', 'dashboard'], queryFn: () => get('/dashboard') })
export const useTeacherProfile = () => useQuery({ queryKey: ['teacher', 'profile'], queryFn: () => get('/profile') })
export const useUpdateTeacherProfile = () => useTeacherMutation((body) => send('put', '/profile', body), ALL)
// Own avatar/cover as an object URL (authenticated); `version` changes after upload/delete to refetch
export const useProfileImage = (kind, enabled, version) =>
  useQuery({
    queryKey: ['teacher', 'profile-image', kind, version],
    queryFn: () => api.get(`/teacher/profile/${kind}`, { responseType: 'blob' }).then((r) => URL.createObjectURL(r.data)),
    enabled,
    staleTime: Infinity,
  })
export const useUploadProfileImage = () =>
  useTeacherMutation(({ kind, file }) => {
    const form = new FormData()
    form.append('file', file)
    return send('post', `/profile/${kind}`, form)
  }, ALL)
export const useDeleteProfileImage = () => useTeacherMutation((kind) => send('delete', `/profile/${kind}`), ALL)
export const useExperiences = () => useQuery({ queryKey: ['teacher', 'experiences'], queryFn: () => get('/profile/experiences') })
export const useSaveExperience = () =>
  useTeacherMutation(
    ({ id, ...body }) => (id ? send('put', `/profile/experiences/${id}`, body) : send('post', '/profile/experiences', body)),
    ALL,
  )
export const useDeleteExperience = () => useTeacherMutation((id) => send('delete', `/profile/experiences/${id}`), ALL)
export const useSubscription = () => useQuery({ queryKey: ['teacher', 'subscription'], queryFn: () => get('/subscription') })

// ----- classes & schedule -----
export const useClasses = () => useQuery({ queryKey: ['teacher', 'classes'], queryFn: () => get('/classes') })
export const useClass = (id) => useQuery({ queryKey: ['teacher', 'classes', id], queryFn: () => get(`/classes/${id}`) })
export const useSubjects = () => useQuery({ queryKey: ['teacher', 'subjects'], queryFn: () => get('/subjects') })
export const useCreateClass = () => useTeacherMutation((body) => send('post', '/classes', body), ALL)
export const useUpdateClass = (id) => useTeacherMutation((body) => send('put', `/classes/${id}`, body), ALL)
export const useCopyTuitionPolicy = (id) =>
  useTeacherMutation((sourceId) => send('post', `/classes/${id}/tuition-policy/copy-from/${sourceId}`), ALL)
export const useClassStatus = (id) => useTeacherMutation((status) => send('post', `/classes/${id}/status`, { status }), ALL)
export const useUpdateSchedule = (id) => useTeacherMutation((body) => send('put', `/classes/${id}/schedule`, body), ALL)
export const useRotateJoinCode = (id) =>
  useTeacherMutation((accepting) => send('post', `/classes/${id}/join-code`, null, accepting == null ? {} : { accepting }), ALL)

export const useClassSessions = (classId) =>
  useQuery({ queryKey: ['teacher', 'sessions', 'class', classId], queryFn: () => get(`/classes/${classId}/sessions`) })
export const useSessions = (from, to) =>
  useQuery({ queryKey: ['teacher', 'sessions', from, to], queryFn: () => get('/sessions', { from, to }) })
export const useCreateSession = (classId) => useTeacherMutation((body) => send('post', `/classes/${classId}/sessions`, body), ALL)
export const useUpdateSession = () => useTeacherMutation(({ id, ...body }) => send('put', `/sessions/${id}`, body), ALL)
export const useCancelSession = () => useTeacherMutation(({ id, reason }) => send('post', `/sessions/${id}/cancel`, { reason }), ALL)
export const useRescheduleSession = () =>
  useTeacherMutation(({ id, ...body }) => send('post', `/sessions/${id}/reschedule`, body), ALL)
export const useRestoreSession =() => useTeacherMutation((id) => send('post', `/sessions/${id}/restore`), ALL)
export const useAttendance = (sessionId) =>
  useQuery({
    queryKey: ['teacher', 'attendance', sessionId],
    queryFn: () => get(`/sessions/${sessionId}/attendance`),
    enabled: !!sessionId,
  })
export const useMarkAttendance = (sessionId) =>
  useTeacherMutation((items) => send('put', `/sessions/${sessionId}/attendance`, { items }), ALL)
// params: { from, to (yyyy-MM-dd), classId? }
export const useAttendanceSummary = (params) =>
  useQuery({
    queryKey: ['teacher', 'attendance-summary', params],
    queryFn: () => get('/attendance/summary', params),
    placeholderData: (prev) => prev,
  })
// Students with more than `threshold` absences in the month of `month` (yyyy-MM-dd, default this month)
export const useAttendanceAlerts = (month, threshold = 2) =>
  useQuery({
    queryKey: ['teacher', 'attendance-alerts', month, threshold],
    queryFn: () => get('/attendance/alerts', { month, threshold }),
    placeholderData: (prev) => prev,
  })
export const useAbsenceRequests = (includeClosed = false) =>
  useQuery({
    queryKey: ['teacher', 'absence-requests', includeClosed],
    queryFn: () => get('/absence-requests', { includeClosed }),
    placeholderData: (prev) => prev,
  })
export const useReviewAbsence = () => useTeacherMutation(({ id, ...body }) => send('post', `/absence-requests/${id}/review`, body), ALL)

// ----- students -----
// filters: { classId, academic: GOOD|NEEDS_SUPPORT|ABSENT, tuition: UNPAID|OVERDUE|PAID, q }
export const useStudents = (filters) =>
  useQuery({ queryKey: ['teacher', 'students', filters ?? {}], queryFn: () => get('/students', filters), placeholderData: (prev) => prev })
export const useStudentSummary = () => useQuery({ queryKey: ['teacher', 'students-summary'], queryFn: () => get('/students/summary') })
export const useCreateStudent = () => useTeacherMutation((body) => send('post', '/students', body), ALL)
export const useUpdateStudent = () => useTeacherMutation(({ id, ...body }) => send('put', `/students/${id}`, body), ALL)
export const useResetStudentPassword = () => useMutation({ mutationFn: (id) => send('post', `/students/${id}/reset-password`) })
export const useClaimInvite = () => useMutation({ mutationFn: (id) => send('post', `/students/${id}/claim-invite`) })
export const useRoster = (classId) =>
  useQuery({ queryKey: ['teacher', 'roster', classId], queryFn: () => get(`/classes/${classId}/roster`) })
export const useEnroll = (classId) => useTeacherMutation((body) => send('post', `/classes/${classId}/enrollments`, body), ALL)
export const useWithdraw = () =>
  useTeacherMutation(({ enrollmentId, leftOn }) => send('post', `/enrollments/${enrollmentId}/withdraw`, { leftOn: leftOn || null }), ALL)
export const usePauseEnrollment = () =>
  useTeacherMutation(({ id, paused }) => send('post', `/enrollments/${id}/pause`, null, { paused }), ALL)
export const useJoinRequests = () => useQuery({ queryKey: ['teacher', 'join-requests'], queryFn: () => get('/join-requests') })
export const useReviewJoinRequest = () => useTeacherMutation(({ id, ...body }) => send('post', `/join-requests/${id}/review`, body), ALL)

// ----- tuition -----
export const useInvoices = (filters) =>
  useQuery({
    queryKey: ['teacher', 'invoices', filters],
    queryFn: () => get('/invoices', filters),
    placeholderData: (prev) => prev,
  })
// Totals of a collection month (invoices whose period overlaps it); params: { month: yyyy-MM-dd, classId? }
export const useInvoiceSummary = (params, enabled = true) =>
  useQuery({
    queryKey: ['teacher', 'invoice-summary', params],
    queryFn: () => get('/invoices/summary', params),
    enabled,
    placeholderData: (prev) => prev,
  })
export const useInvoice = (id) => useQuery({ queryKey: ['teacher', 'invoice', id], queryFn: () => get(`/invoices/${id}`), enabled: !!id })
/** classId '' / null = every open (active or paused) class of the teacher. */
export const useGenerateInvoices = () =>
  useTeacherMutation(({ classId, ...body }) => send('post', '/invoices/generate', { ...body, classId: classId ? Number(classId) : null }), ALL)
export const useUpdateDraft = () => useTeacherMutation(({ id, ...body }) => send('put', `/invoices/${id}`, body), ALL)
export const useDeleteDraft = () => useTeacherMutation((id) => send('delete', `/invoices/${id}`), ALL)
export const useIssueInvoice = () => useTeacherMutation((id) => send('post', `/invoices/${id}/issue`), ALL)
export const useIssueDrafts = () =>
  useTeacherMutation((classId) => send('post', '/invoices/issue-drafts', null, classId ? { classId } : {}), ALL)
export const useVoidInvoice = () => useTeacherMutation(({ id, reason }) => send('post', `/invoices/${id}/void`, { reason }), ALL)
export const useRecordPayment = () => useTeacherMutation(({ id, ...body }) => send('post', `/invoices/${id}/payments`, body), ALL)
export const useVoidPayment = () =>
  useTeacherMutation(
    ({ invoiceId, paymentId, reason }) => send('post', `/invoices/${invoiceId}/payments/${paymentId}/void`, { reason }),
    ALL,
  )
export const useEnrollmentTuition = (enrollmentId) =>
  useQuery({
    queryKey: ['teacher', 'enrollment-tuition', enrollmentId],
    queryFn: () => get(`/enrollments/${enrollmentId}/tuition`),
    enabled: !!enrollmentId,
  })
export const useAddDiscount = (enrollmentId) =>
  useTeacherMutation((body) => send('post', `/enrollments/${enrollmentId}/discounts`, body), ALL)
export const useRemoveDiscount = () => useTeacherMutation((id) => send('delete', `/discounts/${id}`), ALL)
export const useAddAdjustment = (enrollmentId) =>
  useTeacherMutation((body) => send('post', `/enrollments/${enrollmentId}/adjustments`, body), ALL)
export const useRemoveAdjustment = () => useTeacherMutation((id) => send('delete', `/adjustments/${id}`), ALL)
export const useSetTuitionOverride = (enrollmentId) =>
  useTeacherMutation((body) => send('put', `/enrollments/${enrollmentId}/tuition-override`, body), ALL)
export const useAddSurcharge = (enrollmentId) =>
  useTeacherMutation((body) => send('post', `/enrollments/${enrollmentId}/surcharges`, body), ALL)
export const useRemoveSurcharge = () => useTeacherMutation((id) => send('delete', `/surcharges/${id}`), ALL)
export const useCreatePackageInvoice = () =>
  useTeacherMutation((enrollmentId) => send('post', `/enrollments/${enrollmentId}/package-invoice`), ALL)
export const useStudentTuition = (classId) =>
  useQuery({
    queryKey: ['teacher', 'tuition-students', classId],
    queryFn: () => get('/tuition/students', classId ? { classId } : {}),
  })
export const useBankAccounts = () => useQuery({ queryKey: ['teacher', 'bank-accounts'], queryFn: () => get('/bank-accounts') })
export const useAddBankAccount = () => useTeacherMutation((body) => send('post', '/bank-accounts', body), ALL)
export const useSetDefaultBank = () => useTeacherMutation((id) => send('post', `/bank-accounts/${id}/default`), ALL)
export const useRemoveBank = () => useTeacherMutation((id) => send('delete', `/bank-accounts/${id}`), ALL)

// ----- PayOS (online tuition payments to the teacher's own PayOS account) -----
export const usePayosAccount = () => useQuery({ queryKey: ['teacher', 'payos'], queryFn: () => get('/payos') })
export const useConnectPayos = () => useTeacherMutation((body) => send('put', '/payos', body), [['teacher', 'payos'], ['teacher', 'invoices']])
export const useVerifyPayos = () => useTeacherMutation(() => send('post', '/payos/verify'), [['teacher', 'payos'], ['teacher', 'invoices']])
export const useDisconnectPayos = () => useTeacherMutation(() => send('delete', '/payos'), ALL)
// Public /pay/:token URL of an open invoice (same URL on every call)
export const useInvoicePaymentLink = () => useTeacherMutation((invoiceId) => send('post', `/invoices/${invoiceId}/payment-link`), [])

// ----- grade book -----
export const useGradebook = (classId) =>
  useQuery({ queryKey: ['teacher', 'gradebook', classId], queryFn: () => get(`/classes/${classId}/gradebook`), enabled: !!classId })
export const useCreateComponent = (classId) => useTeacherMutation((body) => send('post', `/classes/${classId}/grade-components`, body), ALL)
export const useUpdateComponent = () => useTeacherMutation(({ id, ...body }) => send('put', `/grade-components/${id}`, body), ALL)
export const useDeleteComponent = () => useTeacherMutation((id) => send('delete', `/grade-components/${id}`), ALL)
export const usePublishComponent = () =>
  useTeacherMutation(({ id, published }) => send('post', `/grade-components/${id}/publish`, null, { published }), ALL)
export const useAddGradeItem = () =>
  useTeacherMutation(({ componentId, ...body }) => send('post', `/grade-components/${componentId}/items`, body), ALL)
export const useDeleteGradeItem = () => useTeacherMutation((id) => send('delete', `/grade-items/${id}`), ALL)
export const useSaveScores = (classId) => useTeacherMutation((scores) => send('put', `/classes/${classId}/grade-scores`, { scores }), ALL)
// Copies the components (no scores) of another class into this class, which must have none yet
export const useCopyGradeStructure = (classId) =>
  useTeacherMutation((sourceId) => send('post', `/classes/${classId}/grade-components/copy-from/${sourceId}`), ALL)
export const usePublishFinal = (classId) =>
  useTeacherMutation((published) => send('post', `/classes/${classId}/final-grade/publish`, null, { published }), ALL)

// ----- leads -----
// filters: { classId, status, q }
export const useLeads = (filters) =>
  useQuery({ queryKey: ['teacher', 'leads', filters ?? {}], queryFn: () => get('/leads', filters), placeholderData: (prev) => prev })
export const useLeadSummary = () => useQuery({ queryKey: ['teacher', 'leads-summary'], queryFn: () => get('/leads/summary') })
// Creates a managed student from the enquiry (contact becomes the guardian) and enrols them when classId is set
export const useConvertLead = () => useTeacherMutation(({ id, ...body }) => send('post', `/leads/${id}/convert`, body), ALL)
export const useUpdateLead = () => useTeacherMutation(({ id, ...body }) => send('put', `/leads/${id}`, body), ALL)

// ----- tuition extras -----
export const useReminderSettings = () =>
  useQuery({ queryKey: ['teacher', 'reminder-settings'], queryFn: () => get('/payment-reminder-settings') })
export const useSaveReminderSettings = () => useTeacherMutation((body) => send('put', '/payment-reminder-settings', body), ALL)
export const useMergeStudents = () =>
  useTeacherMutation(({ sourceId, targetId }) => send('post', `/students/${sourceId}/merge-into/${targetId}`), ALL)

// ----- plan & billing -----
export const useBilling = () => useQuery({ queryKey: ['teacher', 'billing'], queryFn: () => get('/billing') })
export const useRequestPlan = () => useTeacherMutation((body) => send('post', '/billing/requests', body), ALL)
export const useCancelPlanRequest = () => useTeacherMutation((id) => send('delete', `/billing/requests/${id}`), ALL)
// Students / open classes / storage against the plan limits (panel on /app/billing + over-limit banner)
export const useUsage = () => useQuery({ queryKey: ['teacher', 'usage'], queryFn: () => get('/usage'), staleTime: 60_000 })
export const useRequestStorageAddon = () => useTeacherMutation((body) => send('post', '/billing/storage-addon-requests', body), ALL)
export const useRenewStorageAddon = () =>
  useTeacherMutation(({ id, billingCycle }) => send('post', `/billing/storage-addons/${id}/renewal-requests`, { billingCycle }), ALL)
// PayOS link (EduScrib account) for a pending plan payment; caller redirects to checkoutUrl
export const usePlanPayosCheckout = () => useTeacherMutation((paymentId) => send('post', `/billing/requests/${paymentId}/payos-checkout`), [])

// ----- question bank & tests (Module 3) -----
export const useSubjectOptions = () => useQuery({ queryKey: ['teacher', 'subject-options'], queryFn: () => get('/subject-options') })
// Partition tree (depth-first) with counts, plus the "not filed" bucket
export const usePartitions = () => useQuery({ queryKey: ['teacher', 'partitions'], queryFn: () => get('/question-partitions') })
export const useSavePartition = () =>
  useTeacherMutation(
    ({ id, ...body }) => (id ? send('put', `/question-partitions/${id}`, body) : send('post', '/question-partitions', body)),
    ALL,
  )
export const useDeletePartition = () =>
  useTeacherMutation(({ id, moveQuestionsTo }) => send('delete', `/question-partitions/${id}`, null, { moveQuestionsTo }), ALL)
// filters: { partitionId, includeChildren, unassigned, missingAnswer, difficulty, q, gradeLevel, source }
export const useQuestions = (filters, enabled = true) =>
  // Keep the previous list while a new filter loads so the page doesn't collapse to a skeleton and jump the scroll
  useQuery({
    queryKey: ['teacher', 'questions', filters],
    queryFn: () => get('/questions', filters),
    enabled,
    placeholderData: (prev) => prev,
  })
export const useSaveQuestion = () =>
  useTeacherMutation(({ id, ...body }) => (id ? send('put', `/questions/${id}`, body) : send('post', '/questions', body)), ALL)
export const useDeleteQuestion = () => useTeacherMutation((id) => send('delete', `/questions/${id}`), ALL)
export const useDuplicateQuestion = () => useTeacherMutation((id) => send('post', `/questions/${id}/duplicate`), ALL)
export const useSetAnswer = () => useTeacherMutation(({ id, choiceId }) => send('put', `/questions/${id}/answer`, { choiceId }), ALL)
export const useRegradeQuestion = () => useTeacherMutation((id) => send('post', `/questions/${id}/regrade`), ALL)
// body: { questionIds, partitionId } — partitionId null = not filed
export const useBulkMoveQuestions = () => useTeacherMutation((body) => send('post', '/questions/bulk-move', body), ALL)
// body: { partitionId, questions: [{ content, explanation, choices: [{ content, correct }] }] }
export const useBulkCreateQuestions = () => useTeacherMutation((body) => send('post', '/questions/bulk', body), ALL)
// Preview only: splits pasted text into questions, nothing is saved
export const useParseQuestionText = () => useMutation({ mutationFn: (text) => send('post', '/questions/parse-text', { text }) })
// Extracts the text of a .docx (paragraphs, table cells, list numbers) for the paste-import box; nothing is stored
export const useExtractDocxText = () =>
  useMutation({
    mutationFn: (file) => {
      const form = new FormData()
      form.append('file', file)
      return send('post', '/questions/extract-text', form)
    },
  })
// Picks random questions per rule without saving: { rules: [{ partitionId, includeChildren, difficultyLevel, questionCount }], excludeQuestionIds }
export const useRandomPick = () => useMutation({ mutationFn: (body) => send('post', '/questions/random-pick', body) })

export const useTests = () => useQuery({ queryKey: ['teacher', 'tests'], queryFn: () => get('/tests') })
export const useTestsOverview = () => useQuery({ queryKey: ['teacher', 'tests-overview'], queryFn: () => get('/tests/overview') })
export const useTest = (id) => useQuery({ queryKey: ['teacher', 'tests', id], queryFn: () => get(`/tests/${id}`), enabled: !!id })
export const useSaveTest = () =>
  useTeacherMutation(({ id, ...body }) => (id ? send('put', `/tests/${id}`, body) : send('post', '/tests', body)), ALL)
export const useDeleteTest = () => useTeacherMutation((id) => send('delete', `/tests/${id}`), ALL)
export const useDuplicateTest = () => useTeacherMutation((id) => send('post', `/tests/${id}/duplicate`), ALL)
export const useTestStatus = (testId) => useTeacherMutation((status) => send('post', `/tests/${testId}/status`, null, { status }), ALL)
// body: { items: [{ questionId, points }], rules } — replaces the question list (points null = 10 shared equally)
export const useSaveTestQuestions = (testId) => useTeacherMutation((body) => send('put', `/tests/${testId}/questions`, body), ALL)
export const useCreateShareLink = (testId) => useTeacherMutation((body) => send('post', `/tests/${testId}/share-links`, body), ALL)
export const useRevokeShareLink = () => useTeacherMutation((id) => send('delete', `/test-share-links/${id}`), ALL)
export const useTestAttempts = (testId) =>
  useQuery({ queryKey: ['teacher', 'test-attempts', testId], queryFn: () => get(`/tests/${testId}/attempts`), enabled: !!testId })
export const useTestStats = (testId) =>
  useQuery({ queryKey: ['teacher', 'test-stats', testId], queryFn: () => get(`/tests/${testId}/stats`), enabled: !!testId })
export const useAttempt = (id) =>
  useQuery({ queryKey: ['teacher', 'attempt', id], queryFn: () => get(`/test-attempts/${id}`), enabled: !!id })
export const useMatchAttempt = () =>
  useTeacherMutation(({ id, studentId }) => send('post', `/test-attempts/${id}/match`, { studentId }), ALL)
export const useExportTestToGradebook = (testId) =>
  useTeacherMutation((body) => send('post', `/tests/${testId}/export-to-gradebook`, body), ALL)
export const useTestGradebookExports = (testId) =>
  useQuery({
    queryKey: ['teacher', 'test-gradebook-exports', testId],
    queryFn: () => get(`/tests/${testId}/gradebook-exports`),
    enabled: !!testId,
  })
export const useAutoMatchAttempts = (testId) => useTeacherMutation(() => send('post', `/tests/${testId}/attempts/auto-match`), ALL)

// ----- reports (Module R + monthly reports) -----
export const useReportGuide = () => useQuery({ queryKey: ['teacher', 'report-guide'], queryFn: () => get('/report-templates/guide') })
export const useReportTemplates = () => useQuery({ queryKey: ['teacher', 'report-templates'], queryFn: () => get('/report-templates') })
export const useUploadTemplate = () =>
  useTeacherMutation(({ id, form }) => (id ? send('put', `/report-templates/${id}`, form) : send('post', '/report-templates', form)), ALL)
export const useDeleteTemplate = () => useTeacherMutation((id) => send('delete', `/report-templates/${id}`), ALL)
export const useExportReport = () => useTeacherMutation(({ id, ...body }) => send('post', `/report-templates/${id}/exports`, body), ALL)
export const useReportExports = () => useQuery({ queryKey: ['teacher', 'report-exports'], queryFn: () => get('/report-exports') })
export const useMonthlyReports = (classId, month) =>
  useQuery({
    queryKey: ['teacher', 'monthly-reports', classId, month],
    queryFn: () => get('/monthly-reports', { classId, month }),
    enabled: !!classId && !!month,
  })
export const useGenerateMonthly = () => useTeacherMutation((body) => send('post', '/monthly-reports/generate', body), ALL)
export const useMonthlyReport = (id) =>
  useQuery({ queryKey: ['teacher', 'monthly-report', id], queryFn: () => get(`/monthly-reports/${id}`), enabled: !!id })
export const useMonthlyComment = () =>
  useTeacherMutation(({ id, teacherComment }) => send('put', `/monthly-reports/${id}/comment`, { teacherComment }), ALL)
export const useRegenerateMonthly = () => useTeacherMutation((id) => send('post', `/monthly-reports/${id}/regenerate`), ALL)
export const usePublishMonthly = () => useTeacherMutation((reportIds) => send('post', '/monthly-reports/publish', { reportIds }), ALL)
export const useUnpublishMonthly = () => useTeacherMutation((id) => send('post', `/monthly-reports/${id}/unpublish`), ALL)

// ----- materials (Module 2) -----
export const useFolders = () => useQuery({ queryKey: ['teacher', 'folders'], queryFn: () => get('/material-folders') })
export const useSaveFolder = () =>
  useTeacherMutation(
    ({ id, ...body }) => (id ? send('put', `/material-folders/${id}`, body) : send('post', '/material-folders', body)),
    ALL,
  )
export const useDeleteFolder = () => useTeacherMutation((id) => send('delete', `/material-folders/${id}`), ALL)
export const useMaterials = (filters) =>
  useQuery({ queryKey: ['teacher', 'materials', filters], queryFn: () => get('/materials', filters), placeholderData: (prev) => prev })
export const useMaterial = (id) =>
  useQuery({ queryKey: ['teacher', 'material', id], queryFn: () => get(`/materials/${id}`), enabled: !!id })
export const useStorageUsage = () => useQuery({ queryKey: ['teacher', 'storage'], queryFn: () => get('/materials/storage') })
export const useUploadMaterial = () => useTeacherMutation((form) => send('post', '/materials', form), ALL)
export const useUpdateMaterial = () => useTeacherMutation(({ id, ...body }) => send('put', `/materials/${id}`, body), ALL)
export const useDeleteMaterial = () => useTeacherMutation((id) => send('delete', `/materials/${id}`), ALL)
export const useShareMaterial = () => useTeacherMutation(({ id, ...body }) => send('put', `/materials/${id}/shares`, body), ALL)
export const useMaterialTags = () => useQuery({ queryKey: ['teacher', 'material-tags'], queryFn: () => get('/material-tags') })
export const useCreateTag = () => useTeacherMutation((tagName) => send('post', '/material-tags', { tagName }), ALL)
export const useDeleteTag = () => useTeacherMutation((id) => send('delete', `/material-tags/${id}`), ALL)
export const useSuggestTags = () => useMutation({ mutationFn: (body) => send('post', '/material-tags/suggest', body) })
