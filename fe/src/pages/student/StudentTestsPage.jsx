import { useState } from 'react'
import { useNavigate } from 'react-router'
import { AlarmClock, ClipboardCheck, ListChecks, PlayCircle, Timer } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import PortalFilter from '../../features/student/components/PortalFilter.jsx'
import { matchPortalFilter, usePortalClasses } from '../../features/student/portalFilter.js'
import Button from '../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../components/ui/Badge.jsx'
import Tabs from '../../components/ui/Tabs.jsx'
import Modal from '../../components/ui/Modal.jsx'
import { EmptyState, QueryState, SkeletonRows } from '../../components/ui/Feedback.jsx'
import { RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import ResultView from '../../features/test-taking/ResultView.jsx'
import { useStudentAttemptResult, useStudentTests } from '../../features/test-taking/api.js'
import { ATTEMPT_STATUS } from '../../lib/labels.js'
import { dateTime, points } from '../../lib/format.js'

// "todo": can start or continue; "submitted": waiting for essay grading; "graded": has a final score
const group = (t) => {
  if (t.canStart || t.lastStatus === 'IN_PROGRESS') return 'todo'
  if (t.lastStatus === 'SUBMITTED') return 'submitted'
  return 'graded'
}

function ResultModal({ attemptId, onClose }) {
  const result = useStudentAttemptResult(attemptId)
  return (
    <Modal open={!!attemptId} onClose={onClose} size="lg" title="Kết quả bài làm">
      {result.isPending ? <SkeletonRows /> : result.data && <ResultView result={result.data} />}
    </Modal>
  )
}

function TestCard({ t, onStart, onResult }) {
  const todo = group(t) === 'todo'
  return (
    <article className="surface relative flex h-full flex-col overflow-hidden rounded-3xl p-5 pl-6 md:p-6 md:pl-7">
      <span
        className={`absolute inset-y-0 left-0 w-1.5 ${todo ? 'bg-primary' : t.lastStatus === 'SUBMITTED' ? 'bg-warning' : 'bg-success'}`}
        aria-hidden="true"
      />
      <div className="flex flex-wrap items-center gap-2">
        <Badge tone="primary">{t.className}</Badge>
        {t.closesAt && (
          <Badge tone="danger">
            <AlarmClock className="size-3.5" strokeWidth={2} /> Hạn {dateTime(t.closesAt)}
          </Badge>
        )}
        {t.lastStatus && <StatusBadge status={ATTEMPT_STATUS[t.lastStatus]} />}
      </div>
      <h2 className="mt-3 text-lg leading-snug font-extrabold tracking-tight text-ink md:text-xl">{t.title}</h2>
      <p className="mt-0.5 text-sm text-ink-muted">{t.teacherName}</p>
      <div className="mt-4 flex flex-wrap gap-x-5 gap-y-2 rounded-2xl bg-[#f1f5f9] px-4 py-3 text-sm font-semibold text-ink">
        <span className="flex items-center gap-1.5">
          <Timer className="size-4 text-primary" strokeWidth={2} /> {t.durationMinutes ? `${t.durationMinutes} phút` : 'Không giới hạn'}
        </span>
        <span className="flex items-center gap-1.5">
          <ListChecks className="size-4 text-primary" strokeWidth={2} /> Lượt {t.attemptsUsed}/{t.maxAttempts}
        </span>
      </div>
      {t.lastScoreOutOf10 != null && (
        <p className="mt-4 text-3xl font-extrabold text-primary">
          {points(t.lastScoreOutOf10)} <span className="text-base font-semibold text-ink-muted">/ 10</span>
        </p>
      )}
      <div className="mt-auto flex flex-wrap gap-2 pt-5">
        {t.canStart && (
          <Button size="lg" className="flex-1" onClick={onStart}>
            <PlayCircle className="size-5" strokeWidth={2} />
            {t.lastStatus === 'IN_PROGRESS' ? 'Làm tiếp' : t.attemptsUsed ? 'Làm lại' : 'Làm bài ngay'}
          </Button>
        )}
        {t.lastAttemptId && t.lastStatus !== 'IN_PROGRESS' && (
          <Button variant="soft" size="lg" className="flex-1" onClick={onResult}>
            Xem kết quả
          </Button>
        )}
        {!t.openNow && !t.lastAttemptId && <span className="text-sm text-ink-muted">Bài chưa mở hoặc đã đóng</span>}
      </div>
    </article>
  )
}

export default function StudentTestsPage() {
  const tests = useStudentTests()
  const navigate = useNavigate()
  const [viewing, setViewing] = useState(null)
  const [tab, setTab] = useState('todo')
  const [filter, setFilter] = useState('')
  const classes = usePortalClasses()
  return (
    <>
      <PageHeader
        icon={ClipboardCheck}
        eyebrow="Cổng học viên"
        title="Bài kiểm tra"
        description="Bài kiểm tra giáo viên giao cho lớp của bạn."
        actions={<PortalFilter value={filter} onChange={setFilter} />}
      />
      <QueryState query={tests}>
        {(all) => {
          const list = all.filter((t) => matchPortalFilter(t, filter, classes))
          const count = (g) => list.filter((t) => group(t) === g).length
          const rows = list.filter((t) => group(t) === tab)
          return (
            <>
              <Tabs
                className="mb-5"
                value={tab}
                onChange={setTab}
                tabs={[
                  { value: 'todo', label: 'Cần làm', count: count('todo') },
                  { value: 'submitted', label: 'Đã nộp', count: count('submitted') },
                  { value: 'graded', label: 'Đã chấm', count: count('graded') },
                ]}
              />
              {rows.length === 0 ? (
                <div className="surface rounded-3xl">
                  <EmptyState
                    icon={ClipboardCheck}
                    title={tab === 'todo' ? 'Không có bài cần làm' : 'Chưa có bài nào'}
                    description="Khi giáo viên mở bài cho lớp, bài sẽ hiện ở đây."
                  />
                </div>
              ) : (
                <RevealGroup className="grid grid-cols-1 gap-4 md:grid-cols-2">
                  {rows.map((t) => (
                    <RevealItem key={t.testId} variant="app">
                      <TestCard
                        t={t}
                        onStart={() => navigate(`/learn/tests/${t.testId}/take`)}
                        onResult={() => setViewing(t.lastAttemptId)}
                      />
                    </RevealItem>
                  ))}
                </RevealGroup>
              )}
            </>
          )
        }}
      </QueryState>
      <ResultModal key={viewing ?? 'none'} attemptId={viewing} onClose={() => setViewing(null)} />
    </>
  )
}
