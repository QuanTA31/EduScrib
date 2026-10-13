import { useCallback, useEffect, useRef, useState } from 'react'
import { useParams } from 'react-router'
import { ArrowLeft } from 'lucide-react'
import Button from '../../components/ui/Button.jsx'
import { ErrorState, SkeletonRows } from '../../components/ui/Feedback.jsx'
import TestRunner from '../../features/test-taking/TestRunner.jsx'
import ResultView from '../../features/test-taking/ResultView.jsx'
import { useAttemptResult, useStartStudentTest } from '../../features/test-taking/api.js'

/** Starts (or resumes) the student's attempt, then runs it; the token stays in memory only. */
export default function StudentTakeTestPage() {
  const { testId } = useParams()
  const start = useStartStudentTest()
  const [token, setToken] = useState(null)
  const [finished, setFinished] = useState(false)
  const started = useRef(false)
  const result = useAttemptResult(token, finished)

  useEffect(() => {
    if (started.current) return
    started.current = true
    start.mutate(Number(testId), { onSuccess: (session) => setToken(session.attemptToken) })
  }, [start, testId])

  const onFinished = useCallback(() => setFinished(true), [])

  return (
    <div className="mx-auto flex max-w-3xl flex-col gap-4">
      <Button variant="ghost" size="sm" to="/learn/tests" className="-ml-2 self-start">
        <ArrowLeft className="size-4" strokeWidth={1.5} /> Bài kiểm tra
      </Button>
      {start.isError ? (
        <ErrorState error={start.error} />
      ) : !token ? (
        <SkeletonRows rows={6} />
      ) : finished ? (
        result.data ? (
          <ResultView result={result.data} />
        ) : (
          <SkeletonRows />
        )
      ) : (
        <TestRunner attemptToken={token} onFinished={onFinished} />
      )}
    </div>
  )
}
