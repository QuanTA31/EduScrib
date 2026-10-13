import { toast } from 'sonner'
import { errorMessage } from '../../../../lib/api.js'

/**
 * After the answer key of a question that already has graded answers changes, offers to regrade those attempts
 * (toast with a "Chấm lại" action). `regrade` is the useRegradeQuestion() mutation.
 */
export function offerRegrade(question, regrade) {
  const answered = question?.usage?.answeredCount ?? 0
  if (!answered) return
  toast(`Câu này đã có ${answered} lượt trả lời được chấm theo đáp án cũ.`, {
    description: 'Chấm lại để cập nhật điểm các bài đã nộp.',
    duration: 12000,
    action: {
      label: 'Chấm lại',
      onClick: () =>
        regrade.mutate(question.id, {
          onSuccess: (r) =>
            toast.success(`Đã chấm lại ${r.attempts} bài làm${r.changedAttempts ? `, ${r.changedAttempts} bài đổi điểm` : ''}.`, {
              description: r.exportedTests?.length
                ? `Điểm của ${r.exportedTests.map((t) => t.title).join(', ')} đã nằm trong bảng điểm — mở bài → Bài làm → "Chuyển điểm vào bảng điểm" để cập nhật.`
                : undefined,
              duration: r.exportedTests?.length ? 12000 : undefined,
            }),
          onError: (e) => toast.error(errorMessage(e)),
        }),
    },
  })
}
