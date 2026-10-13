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
import { useStudentClasses } from '../../features/student/api.js'
import NoClassState from '../../features/student/components/NoClassState.jsx'
import { useStudentAttemptResult, useStudentTests } from '../../features/test-taking/api.js'
import { ATTEMPT_STATUS } from '../../lib/labels.js'
import { dateTime, points } from '../../lib/format.js'

const DAY_MS = 24 * 60 * 60 * 1000

// "todo": not done yet (or an attempt to resume); "done": has attempts; "missed": never done and no longer open
const group = (t, now) => {
  if (t.resumable) return 'todo'
  if (t.attemptsUsed > 0) return 'done'
  if (t.openNow || (t.opensAt && new Date(t.opensAt).getTime() > now)) return 'todo'
  return 'missed'
}

const EDGE = { todo: 'bg-primary', done: 'bg-success', missed: 'bg-line' }

function ResultModal({ attemptId, onClose }) {
  const result = useStudentAttemptResult(attemptId)
  return (
    <Modal open={!!attemptId} onClose={onClose} size="lg" title="Kết quả bài làm">
      {result.isPending ? <SkeletonRows /> : result.data && <ResultView result={result.data} />}
    </Modal>
  )
}

/** Deadline badge: red only when less than 24 hours remain, neutral otherwise or once closed. */
function DeadlineBadges({ t, now }) {
  const closes = t.closesAt ? new Date(t.closesAt).getTime() : null
  const notOpenYet = t.opensAt && new Date(t.opensAt).getTime() > now
  return (
    <>
      {notOpenYet && <Badge tone="info">Mở lúc {dateTime(t.opensAt)}</Badge>}
      {closes != null && (
        <Badge tone={closes > now && closes - now < DAY_MS ? 'danger' : 'neutral'}>
          <AlarmClock className="size-3.5" strokeWidth={2} /> {closes > now ? 'Hạn' : 'Đã đóng'} {dateTime(t.closesAt)}
        </Badge>
      )}
    </>
  )
}

function TestCard({ t, now, onStart, onResult }) {
  const g = group(t, now)
  return (
    <article className="surface relative flex h-full flex-col overflow-hidden rounded-3xl p-5 pl-6 md:p-6 md:pl-7">
      <span className={`absolute inset-y-0 left-0 w-1.5 ${EDGE[g]}`} aria-hidden="true" />
      <div className="flex flex-wrap items-center gap-2">
        <Badge tone="primary">{t.className}</Badge>
        <DeadlineBadges t={t} now={now} />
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
            {t.resumable ? 'Làm tiếp' : t.attemptsUsed ? 'Làm lại' : 'Làm bài ngay'}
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

const EMPTY_TITLE = { todo: 'Không có bài cần làm', done: 'Chưa làm bài nào', missed: 'Không có bài lỡ hạn' }

export default function StudentTestsPage() {
  const tests = useStudentTests()
  const navigate = useNavigate()
  const [viewing, setViewing] = useState(null)
  const [tab, setTab] = useState('todo')
  const [filter, setFilter] = useState('')
  const [now] = useState(() => Date.now())
  const classes = usePortalClasses()
  const noClass = useStudentClasses().data?.length === 0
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
          if (all.length === 0 && noClass) return <NoClassState framed />
          const list = all.filter((t) => matchPortalFilter(t, filter, classes))
          const count = (g) => list.filter((t) => group(t, now) === g).length
          const activeTab = tab === 'missed' && count('missed') === 0 ? 'todo' : tab
          const rows = list.filter((t) => group(t, now) === activeTab)
          const tabs = [
            { value: 'todo', label: 'Cần làm', count: count('todo') },
            { value: 'done', label: 'Đã làm', count: count('done') },
            ...(count('missed') > 0 ? [{ value: 'missed', label: 'Lỡ hạn', count: count('missed') }] : []),
          ]
          return (
            <>
              <Tabs className="mb-5" value={activeTab} onChange={setTab} tabs={tabs} />
              {rows.length === 0 ? (
                <div className="surface rounded-3xl">
                  <EmptyState
                    icon={ClipboardCheck}
                    title={EMPTY_TITLE[activeTab]}
                    description="Khi giáo viên mở bài cho lớp, bài sẽ hiện ở đây."
                  />
                </div>
              ) : (
                <RevealGroup className="grid grid-cols-1 gap-4 md:grid-cols-2">
                  {rows.map((t) => (
                    <RevealItem key={t.testId} variant="app">
                      <TestCard
                        t={t}
                        now={now}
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
