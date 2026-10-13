import { useCallback, useEffect, useRef, useState } from 'react'
import { useParams } from 'react-router'
import { useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, ClipboardCheck, PlayCircle, TriangleAlert } from 'lucide-react'
import { toast } from 'sonner'
import Button from '../../components/ui/Button.jsx'
import { EmptyState, ErrorState, SkeletonRows } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import TestRunner from '../../features/test-taking/TestRunner.jsx'
import ResultView from '../../features/test-taking/ResultView.jsx'
import { useAttemptResult, useStartStudentTest, useStudentTests } from '../../features/test-taking/api.js'
import { errorMessage } from '../../lib/api.js'
import { SCORE_POLICY_HINT } from '../../lib/labels.js'
import { dateTime, points } from '../../lib/format.js'

/** One labelled cell of the confirmation grid. */
function InfoCell({ label, value, sub }) {
  return (
    <div className="rounded-2xl bg-[#f1f5f9] p-3">
      <p className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">{label}</p>
      <p className="mt-1 text-base font-extrabold text-ink">{value}</p>
      {sub && <p className="text-xs text-ink-muted">{sub}</p>}
    </div>
  )
}

/** Confirmation card shown before a new attempt (which uses up one attempt and starts the clock). */
function StartConfirm({ t, starting, onStart }) {
  const lastAttempt = t.attemptsUsed + 1 === t.maxAttempts
  return (
    <Reveal variant="app">
      <section className="surface rounded-3xl p-5 md:p-7">
        <h1 className="text-xl font-extrabold tracking-tight text-ink md:text-2xl">{t.title}</h1>
        <p className="mt-0.5 text-sm text-ink-muted">
          {t.className}
          {t.teacherName ? ` · ${t.teacherName}` : ''}
        </p>
        <div className="mt-5 grid grid-cols-2 gap-3">
          <InfoCell label="Thời gian" value={t.durationMinutes ? `${t.durationMinutes} phút` : 'Không giới hạn'} />
          <InfoCell label="Số câu" value={`${t.questionCount} câu`} sub="Trắc nghiệm 1 đáp án" />
          <InfoCell label="Lượt" value={`Lượt thứ ${t.attemptsUsed + 1}/${t.maxAttempts}`} />
          <InfoCell label="Hạn" value={t.closesAt ? dateTime(t.closesAt) : 'Không có hạn'} />
        </div>
        <p className="mt-4 text-sm text-ink-muted">{SCORE_POLICY_HINT[t.scorePolicy]}</p>
        {t.attemptsUsed > 0 && (
          <div className="mt-4 flex gap-2 rounded-2xl bg-warning/10 p-3 text-sm text-ink">
            <TriangleAlert className="mt-0.5 size-4 shrink-0 text-warning" strokeWidth={2} aria-hidden="true" />
            <p>
              Bạn đã làm {t.attemptsUsed} lượt
              {t.lastScoreOutOf10 != null ? ` (điểm gần nhất ${points(t.lastScoreOutOf10)}/10)` : ''}. Bắt đầu sẽ dùng thêm 1 lượt
              {t.scorePolicy === 'LATEST' ? ' và điểm lượt mới sẽ thay điểm cũ' : ''}.{lastAttempt ? ' Đây là lượt cuối cùng.' : ''}
            </p>
          </div>
        )}
        <p className="mt-4 text-sm font-semibold text-ink">Đồng hồ bắt đầu chạy ngay khi bấm Bắt đầu.</p>
        {t.canStart ? (
          <div className="mt-5 flex flex-col gap-2 sm:flex-row">
            <Button size="lg" className="w-full sm:w-auto" disabled={starting} onClick={onStart}>
              <PlayCircle className="size-5" strokeWidth={2} /> Bắt đầu làm bài
            </Button>
            <Button variant="secondary" size="lg" to="/learn/tests" className="w-full sm:w-auto">
              Để sau
            </Button>
          </div>
        ) : (
          <div className="mt-5 flex flex-col gap-3 sm:flex-row sm:items-center">
            <p className="text-sm text-ink-muted">{t.openNow ? 'Bạn đã dùng hết lượt' : 'Bài chưa mở hoặc đã đóng'}</p>
            <Button variant="secondary" size="lg" to="/learn/tests" className="w-full sm:w-auto">
              Về danh sách bài
            </Button>
          </div>
        )}
      </section>
    </Reveal>
  )
}

/** Resumes an unfinished attempt at once, otherwise asks for confirmation before using up an attempt; the token stays in memory. */
export default function StudentTakeTestPage() {
  const { testId } = useParams()
  const queryClient = useQueryClient()
  // No refetch on window focus: a background refetch would swap the confirm card for a skeleton
  const tests = useStudentTests({ refetchOnMount: 'always', refetchOnWindowFocus: false })
  const start = useStartStudentTest()
  const [token, setToken] = useState(null)
  const [finished, setFinished] = useState(false)
  const started = useRef(false)
  const result = useAttemptResult(token, finished)
  const t = tests.data?.find((x) => x.testId === Number(testId))
  const decided = !tests.isFetching && !!t

  const begin = useCallback(() => {
    if (started.current) return
    started.current = true
    start.mutate(Number(testId), {
      onSuccess: (session) => setToken(session.attemptToken),
      onError: (e) => {
        started.current = false
        toast.error(errorMessage(e))
      },
    })
  }, [start, testId])

  useEffect(() => {
    if (decided && t.resumable) begin()
  }, [decided, t, begin])

  const onFinished = useCallback(() => {
    setFinished(true)
    queryClient.invalidateQueries({ queryKey: ['student', 'tests'] })
  }, [queryClient])

  let body
  if (token) {
    if (!finished) body = <TestRunner attemptToken={token} onFinished={onFinished} />
    else body = result.data ? <ResultView result={result.data} /> : <SkeletonRows />
  } else if (tests.isError) {
    body = <ErrorState error={tests.error} onRetry={() => tests.refetch()} />
  } else if (start.isError && t?.resumable) {
    body = <ErrorState error={start.error} onRetry={begin} />
  } else if (!tests.isFetching && !t) {
    body = (
      <div className="surface rounded-3xl">
        <EmptyState
          icon={ClipboardCheck}
          title="Không tìm thấy bài kiểm tra"
          description="Bài có thể đã bị xoá hoặc bạn không còn học lớp được giao."
          action={<Button to="/learn/tests">Về danh sách bài</Button>}
        />
      </div>
    )
  } else if (!decided || t.resumable) {
    body = <SkeletonRows rows={6} />
  } else {
    body = <StartConfirm t={t} starting={start.isPending} onStart={begin} />
  }

  return (
    <div className="mx-auto flex max-w-3xl flex-col gap-4">
      <Button variant="ghost" size="sm" to="/learn/tests" className="-ml-2 self-start">
        <ArrowLeft className="size-4" strokeWidth={1.5} /> Bài kiểm tra
      </Button>
      {body}
    </div>
  )
}
