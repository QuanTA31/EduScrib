import { toast } from 'sonner'
import { CheckCircle2, CircleMinus, XCircle } from 'lucide-react'
import Modal from '../../../../components/ui/Modal.jsx'
import Button from '../../../../components/ui/Button.jsx'
import { StatusBadge } from '../../../../components/ui/Badge.jsx'
import { Field, Select } from '../../../../components/ui/Field.jsx'
import { SkeletonRows } from '../../../../components/ui/Feedback.jsx'
import { useAttempt, useMatchAttempt, useStudents } from '../../api.js'
import { errorMessage } from '../../../../lib/api.js'
import { ATTEMPT_STATUS } from '../../../../lib/labels.js'
import { choiceLetter, dateTime, points } from '../../../../lib/format.js'

function Verdict({ answer }) {
  if (answer.selectedChoiceId == null) return <CircleMinus className="size-5 text-ink-muted" strokeWidth={1.75} aria-label="Bỏ trống" />
  if (answer.correct) return <CheckCircle2 className="size-5 text-success" strokeWidth={1.75} aria-label="Đúng" />
  return <XCircle className="size-5 text-danger" strokeWidth={1.75} aria-label="Sai" />
}

/** One answer: the choices with the correct one in green and the taker's choice marked. */
function AnswerBlock({ answer }) {
  const q = answer.question
  return (
    <li className="flex flex-col gap-2 rounded-2xl border border-line p-3 text-sm">
      <div className="flex items-start justify-between gap-3">
        <p className="font-semibold whitespace-pre-line">
          Câu {answer.number}. {q.content}
        </p>
        <span className="flex shrink-0 items-center gap-2">
          <span className="text-xs text-ink-muted tabular-nums">
            {points(answer.awardedPoints)}/{points(answer.points)}
          </span>
          <Verdict answer={answer} />
        </span>
      </div>
      <ul className="flex flex-col gap-1">
        {q.choices.map((c, i) => {
          const chosen = answer.selectedChoiceId === c.id
          return (
            <li
              key={c.id}
              className={`rounded-lg px-2 py-1 ${c.correct ? 'bg-success/10 font-semibold text-success' : chosen ? 'bg-danger/10 text-danger' : 'text-ink-muted'}`}
            >
              {choiceLetter(i)}. {c.content} {chosen && '← đã chọn'}
            </li>
          )
        })}
      </ul>
      {answer.selectedChoiceId == null && <p className="text-xs text-ink-muted">Bỏ trống</p>}
    </li>
  )
}

function AttemptDialog({ attemptId, onClose }) {
  const attempt = useAttempt(attemptId)
  const match = useMatchAttempt()
  const students = useStudents()
  const a = attempt.data

  return (
    <Modal
      open
      onClose={onClose}
      size="lg"
      title={a ? `Bài làm của ${a.summary.takerName}` : 'Bài làm'}
      subtitle={a ? `${a.testTitle} · nộp ${dateTime(a.summary.submittedAt)}` : undefined}
      footer={
        <Button variant="secondary" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      {!a ? (
        <SkeletonRows />
      ) : (
        <div className="flex flex-col gap-4">
          <div className="grid grid-cols-2 gap-3 rounded-2xl bg-[#f1f5f9] p-3 text-sm sm:grid-cols-4">
            <div>
              <p className="text-xs text-ink-muted">Trạng thái</p>
              <StatusBadge status={ATTEMPT_STATUS[a.summary.status]} />
            </div>
            <div>
              <p className="text-xs text-ink-muted">Số câu đúng</p>
              <p className="font-semibold">
                {a.summary.correctCount}/{a.summary.questionCount}
              </p>
            </div>
            <div>
              <p className="text-xs text-ink-muted">Điểm bài</p>
              <p className="font-semibold">
                {points(a.summary.totalScore)} / {points(a.summary.maxScore)}
              </p>
            </div>
            <div>
              <p className="text-xs text-ink-muted">Thang 10</p>
              <p className="text-lg font-bold text-primary">{points(a.summary.scoreOutOf10)}</p>
            </div>
          </div>
          {a.summary.anonymous && (
            <Field
              label="Người làm là học viên nào?"
              hint={
                a.summary.autoMatched
                  ? 'Hệ thống tự ghép vì tên trùng khớp học viên trong lớp — đổi nếu chưa đúng.'
                  : 'Ghép bài làm bằng link với học viên để chuyển điểm vào bảng điểm và báo cáo tháng.'
              }
            >
              {(id) => (
                <Select
                  id={id}
                  value={a.summary.studentId ?? ''}
                  onChange={(e) =>
                    match.mutate(
                      { id: a.summary.id, studentId: e.target.value ? Number(e.target.value) : null },
                      { onSuccess: () => toast.success('Đã ghép học viên'), onError: (err) => toast.error(errorMessage(err)) },
                    )
                  }
                >
                  <option value="">— Chưa ghép —</option>
                  {students.data?.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.displayName}
                    </option>
                  ))}
                </Select>
              )}
            </Field>
          )}
          <ul className="flex flex-col gap-3">
            {a.answers.map((answer) => (
              <AnswerBlock key={answer.testQuestionId} answer={answer} />
            ))}
          </ul>
        </div>
      )}
    </Modal>
  )
}

export default function AttemptModal({ attemptId, onClose }) {
  if (!attemptId) return null
  return <AttemptDialog key={attemptId} attemptId={attemptId} onClose={onClose} />
}
