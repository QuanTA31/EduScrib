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

/** Delays before the two automatic retries of a failed save. */
const RETRY_DELAYS = [1000, 3000]
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

/**
 * Runs one attempt: shows single-choice questions, saves every click (retrying failures and flagging unsaved ones), counts
 * down, submits after flushing pending saves (also when time is up). `onSessionLost` is called when the attempt token is
 * no longer valid (opened elsewhere).
 */
export default function TestRunner({ attemptToken, onFinished, onSessionLost }) {
  const session = useAttemptSession(attemptToken)
  const submit = useSubmitAttempt(attemptToken)
  const [answers, setAnswers] = useState({})
  const [saving, setSaving] = useState(0)
  const [failed, setFailed] = useState({})
  const pending = useRef(new Set())
  const latest = useRef({})
  const failedRef = useRef({})
  const flushRef = useRef(null)
  const data = session.data
  const sessionStatus = session.error?.response?.status

  useEffect(() => {
    if (data && data.status !== 'IN_PROGRESS') onFinished()
  }, [data, onFinished])

  useEffect(() => {
    if (sessionStatus === 404 && onSessionLost) onSessionLost()
  }, [sessionStatus, onSessionLost])

  const selectedOf = (q) => (q.testQuestionId in answers ? answers[q.testQuestionId] : q.selectedChoiceId)

  /** Updates the set of unsaved questions (state for rendering, ref for async readers). */
  const markFailed = (id, choiceId) => {
    const next = { ...failedRef.current }
    if (choiceId === undefined) delete next[id]
    else next[id] = choiceId
    failedRef.current = next
    setFailed(next)
  }

  /** Saves one choice with up to two automatic retries; only the newest choice of a question is worth saving. */
  const persist = async (id, choiceId) => {
    for (let attempt = 0; attempt <= RETRY_DELAYS.length; attempt += 1) {
      try {
        await saveAnswer(attemptToken, { testQuestionId: id, choiceId })
        if (latest.current[id] === choiceId) markFailed(id)
        return
      } catch (e) {
        const status = e?.response?.status
        if (status === 409) {
          toast.info(errorMessage(e, 'Bài kiểm tra đã đóng'), { id: 'attempt-closed' })
          return onFinished()
        }
        if (status === 404) {
          if (onSessionLost) onSessionLost()
          else toast.error('Phiên làm bài không còn hợp lệ')
          return
        }
        if (latest.current[id] !== choiceId) return
        if (attempt < RETRY_DELAYS.length) {
          await sleep(RETRY_DELAYS[attempt])
          if (latest.current[id] !== choiceId) return
        }
      }
    }
    markFailed(id, choiceId)
  }

  /** Runs a save and tracks it so that submitting can wait for it. */
  const track = (id, choiceId) => {
    setSaving((n) => n + 1)
    const request = persist(id, choiceId).finally(() => {
      pending.current.delete(request)
      setSaving((n) => n - 1)
    })
    pending.current.add(request)
  }

  const select = (q, choiceId) => {
    setAnswers((a) => ({ ...a, [q.testQuestionId]: choiceId }))
    latest.current[q.testQuestionId] = choiceId
    track(q.testQuestionId, choiceId)
  }

  /** Sends every unsaved answer again. */
  const retryFailed = () => Object.entries(failedRef.current).forEach(([id, choiceId]) => track(Number(id), choiceId))

  // Set while a submit is in flight so time-up and the submit button cannot both submit
  const submitting = useRef(false)

  const doSubmit = useCallback(() => {
    submit.mutate(undefined, {
      onSuccess: onFinished,
      onError: (e) => {
        submitting.current = false
        toast.error(errorMessage(e))
      },
    })
  }, [submit, onFinished])

  /** Re-sends unsaved answers, waits for every save, then submits (time up: no question asked). */
  const flushAndSubmit = async ({ expired = false } = {}) => {
    if (submitting.current) return
    submitting.current = true
    retryFailed()
    await Promise.allSettled([...pending.current])
    const unsaved = Object.keys(failedRef.current).length
    if (
      !expired &&
      unsaved > 0 &&
      !window.confirm(`${unsaved} câu chưa lưu được (kiểm tra mạng). Vẫn nộp bài? Các câu này sẽ tính là bỏ trống.`)
    ) {
      submitting.current = false
      return
    }
    doSubmit()
  }

  useEffect(() => {
    flushRef.current = flushAndSubmit
  })
  const onExpire = useCallback(() => flushRef.current?.({ expired: true }), [])

  if (session.isPending) return <SkeletonRows rows={6} />
  if (session.isError) return sessionStatus === 404 && onSessionLost ? null : <ErrorState error={session.error} onRetry={session.refetch} />
  if (data.status !== 'IN_PROGRESS') return null

  const answered = data.questions.filter((q) => selectedOf(q) != null).length
  const failedCount = Object.keys(failed).length

  /** Asks for confirmation (mentioning blank questions); cancelling from the bottom button scrolls to the first blank one. */
  const confirmSubmit = (fromBottom) => {
    const blank = data.questions.length - answered
    const ok = window.confirm(blank > 0 ? `Còn ${blank} câu chưa làm. Vẫn nộp bài?` : 'Nộp bài?')
    if (ok) return flushAndSubmit()
    if (fromBottom && blank > 0) {
      const first = data.questions.find((q) => selectedOf(q) == null)
      document.getElementById(`q-${first.number}`)?.scrollIntoView({ behavior: 'smooth', block: 'start' })
    }
  }

  return (
    <div className="flex flex-col gap-4">
      <div className="sticky top-0 z-20 -mx-4 flex flex-wrap items-center justify-between gap-3 border-b border-line bg-app/95 px-4 py-3 backdrop-blur md:top-16 md:mx-0 md:rounded-lg md:border md:bg-paper md:shadow-card">
        <div className="min-w-0">
          <p className="truncate font-semibold">{data.testTitle}</p>
          <p className="flex flex-wrap items-center gap-x-1.5 text-xs text-ink-muted">
            {data.takerName} · đã làm {answered}/{data.questions.length} câu ·
            {failedCount > 0 ? (
              <>
                <span className="font-semibold text-danger">Chưa lưu {failedCount} câu</span>
                <Button type="button" size="xs" variant="danger-ghost" onClick={retryFailed}>
                  Thử lại
                </Button>
              </>
            ) : saving > 0 ? (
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
          {data.deadlineAt && <Countdown deadlineAt={data.deadlineAt} serverNow={data.serverNow} onExpire={onExpire} />}
          <Button variant="solid" size="sm" disabled={submit.isPending} onClick={() => confirmSubmit(false)}>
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
              className={`inline-flex size-11 items-center justify-center rounded-md text-sm font-medium ${done ? 'bg-primary text-white' : 'bg-paper text-ink-muted shadow-card'} ${q.testQuestionId in failed ? 'ring-2 ring-danger' : ''}`}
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
      <Button variant="solid" className="self-center" disabled={submit.isPending} onClick={() => confirmSubmit(true)}>
        <Send className="size-4" strokeWidth={1.5} /> Nộp bài
      </Button>
    </div>
  )
}
