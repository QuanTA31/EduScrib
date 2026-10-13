import { useCallback, useEffect, useRef, useState } from 'react'
import { toast } from 'sonner'
import { CheckCircle2, Clock, Loader2, Send } from 'lucide-react'
import Button from '../../components/ui/Button.jsx'
import { SkeletonRows, ErrorState } from '../../components/ui/Feedback.jsx'
import { saveAnswer, useAttemptSession, useSubmitAttempt } from './api.js'
import { errorMessage } from '../../lib/api.js'
import { choiceLetter, points } from '../../lib/format.js'

function Countdown({ deadlineAt, serverNow, onExpire }) {
  // Clock offset between server and this device, measured once when the timer mounts
  const [offset] = useState(() => new Date(serverNow).getTime() - Date.now())
  const [left, setLeft] = useState(() => new Date(deadlineAt).getTime() - (Date.now() + offset))
  useEffect(() => {
    const timer = setInterval(() => {
      const next = new Date(deadlineAt).getTime() - (Date.now() + offset)
      setLeft(next)
      if (next <= 0) {
        clearInterval(timer)
        onExpire()
      }
    }, 1000)
    return () => clearInterval(timer)
  }, [deadlineAt, offset, onExpire])
  const seconds = Math.max(0, Math.floor(left / 1000))
  const mm = String(Math.floor(seconds / 60)).padStart(2, '0')
  const ss = String(seconds % 60).padStart(2, '0')
  return (
    <span
      role="timer"
      aria-live="off"
      className={`inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 font-mono text-lg font-semibold ${seconds < 60 ? 'bg-danger/10 text-danger' : 'bg-app text-ink'}`}
    >
      <Clock className="size-4" strokeWidth={1.75} /> {mm}:{ss}
    </span>
  )
}

/** One single-choice question: choices A–F as large radio buttons (a click saves immediately). */
function QuestionCard({ question, selected, onSelect }) {
  return (
    <li id={`q-${question.number}`} className="scroll-mt-24 surface rounded-2xl p-5">
      <div className="mb-3 flex items-start justify-between gap-3">
        <p className="font-medium whitespace-pre-line">
          <span className="text-primary">Câu {question.number}.</span> {question.content}
        </p>
        <span className="shrink-0 text-xs text-ink-muted">{points(question.points)} điểm</span>
      </div>
      <div className="flex flex-col gap-2" role="radiogroup" aria-label={`Câu ${question.number}`}>
        {question.choices.map((c, i) => {
          const active = selected === c.id
          return (
            <button
              key={c.id}
              type="button"
              role="radio"
              aria-checked={active}
              onClick={() => onSelect(c.id)}
              className={`flex min-h-12 items-center gap-3 rounded-xl border px-3 py-2 text-left text-sm transition-colors ${
                active ? 'border-primary bg-primary-soft text-ink' : 'border-line hover:bg-app'
              }`}
            >
              <span
                className={`inline-flex size-7 shrink-0 items-center justify-center rounded-full border text-xs font-semibold ${
                  active ? 'border-primary bg-primary text-white' : 'border-line text-ink-muted'
                }`}
              >
                {choiceLetter(i)}
              </span>
              {c.content}
            </button>
          )
        })}
      </div>
    </li>
  )
}

/** Runs one attempt: shows single-choice questions, saves every click, counts down, submits (also when time is up). */
export default function TestRunner({ attemptToken, onFinished }) {
  const session = useAttemptSession(attemptToken)
  const submit = useSubmitAttempt(attemptToken)
  const [answers, setAnswers] = useState({})
  const [saving, setSaving] = useState(0)
  const pending = useRef(new Set())
  const data = session.data

  useEffect(() => {
    if (data && data.status !== 'IN_PROGRESS') onFinished()
  }, [data, onFinished])

  const selectedOf = (q) => (q.testQuestionId in answers ? answers[q.testQuestionId] : q.selectedChoiceId)

  const select = (q, choiceId) => {
    setAnswers((a) => ({ ...a, [q.testQuestionId]: choiceId }))
    setSaving((n) => n + 1)
    const request = saveAnswer(attemptToken, { testQuestionId: q.testQuestionId, choiceId })
      .catch((e) => {
        if (e?.response?.status === 409) onFinished()
        else toast.error(errorMessage(e, 'Chưa lưu được câu trả lời, kiểm tra kết nối mạng'))
      })
      .finally(() => {
        pending.current.delete(request)
        setSaving((n) => n - 1)
      })
    pending.current.add(request)
  }

  const doSubmit = useCallback(() => {
    submit.mutate(undefined, { onSuccess: onFinished, onError: (e) => toast.error(errorMessage(e)) })
  }, [submit, onFinished])

  // Wait for answers still being saved, then submit
  const flushAndSubmit = async () => {
    await Promise.allSettled([...pending.current])
    doSubmit()
  }

  if (session.isPending) return <SkeletonRows rows={6} />
  if (session.isError) return <ErrorState error={session.error} onRetry={session.refetch} />
  if (data.status !== 'IN_PROGRESS') return null

  const answered = data.questions.filter((q) => selectedOf(q) != null).length

  return (
    <div className="flex flex-col gap-4">
      <div className="sticky top-0 z-20 -mx-4 flex flex-wrap items-center justify-between gap-3 border-b border-line bg-app/95 px-4 py-3 backdrop-blur md:top-16 md:mx-0 md:rounded-lg md:border md:bg-paper md:shadow-card">
        <div className="min-w-0">
          <p className="truncate font-semibold">{data.testTitle}</p>
          <p className="flex items-center gap-1.5 text-xs text-ink-muted">
            {data.takerName} · đã làm {answered}/{data.questions.length} câu ·
            {saving > 0 ? (
              <>
                <Loader2 className="size-3 animate-spin" /> đang lưu
              </>
            ) : (
              <>
                <CheckCircle2 className="size-3 text-success" /> đã lưu
              </>
            )}
          </p>
        </div>
        <div className="flex items-center gap-2">
          {data.deadlineAt && <Countdown deadlineAt={data.deadlineAt} serverNow={data.serverNow} onExpire={doSubmit} />}
          <Button
            variant="solid"
            size="sm"
            disabled={submit.isPending}
            onClick={() =>
              window.confirm(
                answered < data.questions.length ? `Còn ${data.questions.length - answered} câu chưa làm. Vẫn nộp bài?` : 'Nộp bài?',
              ) && flushAndSubmit()
            }
          >
            <Send className="size-4" strokeWidth={1.5} /> Nộp bài
          </Button>
        </div>
      </div>
      <nav aria-label="Danh sách câu" className="flex flex-wrap gap-1.5">
        {data.questions.map((q) => {
          const done = selectedOf(q) != null
          return (
            <a
              key={q.testQuestionId}
              href={`#q-${q.number}`}
              className={`inline-flex size-9 items-center justify-center rounded-md text-sm font-medium ${done ? 'bg-primary text-white' : 'bg-paper text-ink-muted shadow-card'}`}
            >
              {q.number}
            </a>
          )
        })}
      </nav>
      <ol className="flex flex-col gap-4">
        {data.questions.map((q) => (
          <QuestionCard key={q.testQuestionId} question={q} selected={selectedOf(q)} onSelect={(choiceId) => select(q, choiceId)} />
        ))}
      </ol>
      <Button
        variant="solid"
        className="self-center"
        disabled={submit.isPending}
        onClick={() => window.confirm('Nộp bài?') && flushAndSubmit()}
      >
        <Send className="size-4" strokeWidth={1.5} /> Nộp bài
      </Button>
    </div>
  )
}
