import { CheckCircle2, CircleMinus, XCircle } from 'lucide-react'
import { Card, CardBody } from '../../components/ui/Card.jsx'
import { choiceLetter, dateTime, points } from '../../lib/format.js'

/** Result after submitting; what is shown depends on the teacher's "result visibility" setting. */
export default function ResultView({ result }) {
  const hidden = result.visibility === 'HIDDEN'
  return (
    <div className="flex flex-col gap-4">
      <Card>
        <CardBody className="flex flex-col items-center gap-3 py-8 text-center">
          <CheckCircle2 className="size-10 text-success" strokeWidth={1.5} />
          <p className="text-lg font-semibold">Đã nộp bài {result.testTitle}</p>
          <p className="text-sm text-ink-muted">
            {result.takerName} · {dateTime(result.submittedAt)}
          </p>
          {hidden ? (
            <p className="text-sm text-ink-muted">Giáo viên sẽ thông báo kết quả sau.</p>
          ) : (
            <div>
              <p className="text-5xl font-bold text-primary">{points(result.scoreOutOf10)}</p>
              <p className="mt-1 text-sm text-ink-muted">
                điểm (thang 10) · đúng {result.correctCount}/{result.questionCount} câu · {points(result.score)}/{points(result.maxScore)} điểm bài
              </p>
            </div>
          )}
        </CardBody>
      </Card>
      {result.questions.length > 0 && (
        <ol className="flex flex-col gap-3">
          {result.questions.map((q) => (
            <li key={q.number} className="surface rounded-2xl p-4 text-sm">
              <div className="mb-2 flex items-start justify-between gap-3">
                <p className="font-medium whitespace-pre-line">
                  Câu {q.number}. {q.content}
                </p>
                <span className="flex shrink-0 items-center gap-1.5 text-xs text-ink-muted">
                  {points(q.awardedPoints)}/{points(q.points)}
                  {q.selectedChoiceId == null ? (
                    <CircleMinus className="size-4 text-ink-muted" aria-label="Bỏ trống" />
                  ) : q.correct ? (
                    <CheckCircle2 className="size-4 text-success" aria-label="Đúng" />
                  ) : (
                    <XCircle className="size-4 text-danger" aria-label="Sai" />
                  )}
                </span>
              </div>
              <ul className="flex flex-col gap-1">
                {q.choices.map((c, i) => {
                  const chosen = q.selectedChoiceId === c.id
                  return (
                    <li
                      key={c.id}
                      className={`rounded-lg px-2 py-1 ${c.correct ? 'bg-success/10 text-success' : chosen ? 'bg-danger/10 text-danger' : 'text-ink-muted'}`}
                    >
                      {choiceLetter(i)}. {c.content} {chosen && '← bạn chọn'}
                    </li>
                  )
                })}
              </ul>
              {q.selectedChoiceId == null && <p className="mt-1 text-xs text-ink-muted">Bạn bỏ trống câu này.</p>}
              {q.explanation && <p className="mt-2 text-xs text-ink-muted">Lời giải: {q.explanation}</p>}
            </li>
          ))}
        </ol>
      )}
    </div>
  )
}
