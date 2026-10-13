import { useState } from 'react'
import { useNavigate } from 'react-router'
import { ClipboardCheck, FileQuestion, Gauge, Library, Plus, Search, Timer, TriangleAlert, Users } from 'lucide-react'
import PageHeader from '../../../components/ui/PageHeader.jsx'
import Tabs from '../../../components/ui/Tabs.jsx'
import StatCard from '../../../components/ui/StatCard.jsx'
import Button from '../../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../../components/ui/Badge.jsx'
import { Card } from '../../../components/ui/Card.jsx'
import { Input } from '../../../components/ui/Field.jsx'
import DataTable from '../../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import { useTests, useTestsOverview } from '../../../features/teacher/api.js'
import { TEST_STATUS } from '../../../lib/labels.js'
import { dateTime, points } from '../../../lib/format.js'

const STATUS_FILTERS = [
  { value: 'all', label: 'Tất cả' },
  { value: 'PUBLISHED', label: 'Đang mở' },
  { value: 'CLOSED', label: 'Đã đóng' },
  { value: 'DRAFT', label: 'Bản nháp' },
]

function TestStats({ list }) {
  const overview = useTestsOverview()
  const navigate = useNavigate()
  const o = overview.data
  const missing = o?.missingAnswerQuestions ?? 0
  const diff = o ? o.attemptsThisMonth - o.attemptsLastMonth : 0
  return (
    <div className="mb-6 grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
      <div className="surface rounded-2xl p-5">
        <div className="flex items-start justify-between">
          <p className="pt-1 text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">Tổng số đề quản lý</p>
          <span className="inline-flex size-10 items-center justify-center rounded-full bg-primary-soft text-primary">
            <ClipboardCheck className="size-5" strokeWidth={1.75} />
          </span>
        </div>
        <p className="mt-2 text-2xl font-extrabold tracking-tight text-ink md:text-[1.75rem]">
          {o?.totalTests ?? list.length} <span className="text-sm font-medium text-ink-muted">đề</span>
        </p>
        <div className="mt-2 flex flex-wrap gap-1.5 text-xs font-bold">
          <span className="inline-flex items-center gap-1.5 rounded-full bg-[#f1f5f9] px-2.5 py-1">
            <span className="size-2 rounded-full bg-success" /> {o?.openTests ?? 0} đang mở
          </span>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-[#f1f5f9] px-2.5 py-1">
            <span className="size-2 rounded-full bg-ink-muted" /> {o?.closedTests ?? 0} đã đóng
          </span>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-[#f1f5f9] px-2.5 py-1">
            <span className="size-2 rounded-full bg-warning" /> {o?.draftTests ?? 0} nháp
          </span>
        </div>
      </div>
      <StatCard
        label="Lượt làm tháng này"
        value={o?.attemptsThisMonth ?? '…'}
        icon={Users}
        tone="info"
        hint={o ? `${diff >= 0 ? '+' : ''}${diff} so với tháng trước` : undefined}
      />
      <StatCard
        label="Điểm trung bình"
        value={o?.averageOutOf10 != null ? `${points(o.averageOutOf10)} / 10` : '—'}
        icon={Gauge}
        tone="success"
        hint="Tự chấm theo đáp án đúng"
      />
      <button
        type="button"
        className="rounded-2xl text-left transition-transform hover:-translate-y-0.5"
        onClick={() => navigate(missing ? '/app/question-bank?missing=1' : '/app/question-bank')}
        aria-label="Mở ngân hàng đề"
      >
        <StatCard
          className="h-full"
          label="Ngân hàng đề"
          value={o ? `${o.questionBankSize} câu` : '…'}
          icon={missing ? TriangleAlert : Library}
          tone={missing ? 'accent' : 'primary'}
          hint={missing ? `${missing} câu chưa có đáp án — bấm để đặt` : 'Mọi câu đã có đáp án'}
        />
      </button>
    </div>
  )
}

/** Badges of the classes a test is given to, or "Link tự do" when it has none. */
function classBadges(t) {
  const names = t.classNames?.length ? t.classNames : t.className ? [t.className] : []
  return (
    <span className="mt-1 flex flex-wrap gap-1">
      {names.map((name) => (
        <Badge key={name} tone="primary">
          {name}
        </Badge>
      ))}
      {!names.length && <Badge>Link tự do</Badge>}
    </span>
  )
}

function TestList() {
  const tests = useTests()
  const navigate = useNavigate()
  const [status, setStatus] = useState('all')
  const [keyword, setKeyword] = useState('')
  return (
    <QueryState query={tests}>
      {(list) => {
        const kw = keyword.trim().toLowerCase()
        const rows = list.filter((t) => (status === 'all' || t.status === status) && (!kw || t.title.toLowerCase().includes(kw)))
        return (
          <>
            <TestStats list={list} />
            <Card>
              <div className="flex flex-col gap-3 px-5 pt-5 pb-3 md:px-6 lg:flex-row lg:items-center lg:justify-between">
                <div className="lg:w-96">
                  <Input
                    icon={Search}
                    type="search"
                    value={keyword}
                    onChange={(e) => setKeyword(e.target.value)}
                    placeholder="Tìm theo tên bài kiểm tra…"
                    aria-label="Tìm bài kiểm tra"
                    className="rounded-full"
                  />
                </div>
                <Tabs
                  value={status}
                  onChange={setStatus}
                  tabs={STATUS_FILTERS.map((f) => ({
                    ...f,
                    count: f.value === 'all' ? list.length : list.filter((t) => t.status === f.value).length,
                  }))}
                />
              </div>
              <DataTable
                rows={rows}
                onRowClick={(t) => navigate(`/app/tests/${t.id}`)}
                mobileTitle={(t) => (
                  <span className="block min-w-0">
                    <span className="block font-bold text-ink">{t.title}</span>
                    {classBadges(t)}
                  </span>
                )}
                empty={
                  <EmptyState
                    icon={ClipboardCheck}
                    title={list.length ? 'Không có bài phù hợp' : 'Chưa có bài kiểm tra'}
                    description="Thêm câu hỏi vào ngân hàng đề, rồi tạo bài thi để giao cho lớp hoặc gửi link + mã cho học viên."
                    action={
                      !list.length && (
                        <Button size="sm" onClick={() => navigate('/app/tests/new')}>
                          Tạo bài thi
                        </Button>
                      )
                    }
                  />
                }
                columns={[
                  {
                    key: 'title',
                    header: 'Tên bài kiểm tra & lớp',
                    hideOnMobile: true,
                    render: (t) => (
                      <div className="flex items-center gap-3">
                        <span
                          className={`inline-flex size-11 shrink-0 items-center justify-center rounded-2xl ${
                            t.status === 'DRAFT' ? 'bg-accent-soft text-accent-strong' : t.status === 'PUBLISHED' ? 'bg-primary-soft text-primary' : 'bg-[#f1f5f9] text-ink-muted'
                          }`}
                        >
                          <FileQuestion className="size-5" strokeWidth={1.75} />
                        </span>
                        <span className="min-w-0">
                          <span className="block font-bold text-ink">{t.title}</span>
                          {classBadges(t)}
                        </span>
                      </div>
                    ),
                  },
                  {
                    key: 'questions',
                    header: 'Cấu trúc',
                    render: (t) => (
                      <span>
                        <span className="block font-semibold">
                          {t.questionCount} câu · {points(t.maxScore)} điểm
                        </span>
                        {t.missingAnswerCount > 0 ? (
                          <span className="text-xs font-semibold text-accent-strong">{t.missingAnswerCount} câu thiếu đáp án</span>
                        ) : (
                          <span className="text-xs text-ink-muted">Trắc nghiệm, tự chấm</span>
                        )}
                      </span>
                    ),
                  },
                  {
                    key: 'time',
                    header: 'Thời gian & hạn',
                    render: (t) => (
                      <span>
                        <span className="flex items-center gap-1.5 font-semibold md:justify-start">
                          <Timer className="size-4 text-primary" strokeWidth={1.75} /> {t.durationMinutes ? `${t.durationMinutes} phút` : 'Không giới hạn'}
                        </span>
                        <span className="text-xs text-ink-muted">{t.closesAt ? `Đóng ${dateTime(t.closesAt)}` : 'Chưa đặt hạn'}</span>
                      </span>
                    ),
                  },
                  {
                    key: 'attempts',
                    header: 'Bài nộp',
                    render: (t) => (
                      <span className="inline-flex flex-col gap-1 md:items-start">
                        <span className="font-semibold">
                          {t.assignedStudentCount ? `${t.submittedStudentCount}/${t.assignedStudentCount} học viên` : `${t.attemptCount} bài`}
                        </span>
                        {t.assignedStudentCount > 0 && t.attemptCount > t.submittedStudentCount && (
                          <span className="text-xs text-ink-muted">{t.attemptCount} lượt nộp</span>
                        )}
                      </span>
                    ),
                  },
                  { key: 'status', header: 'Trạng thái', render: (t) => <StatusBadge status={TEST_STATUS[t.status]} /> },
                ]}
              />
            </Card>
          </>
        )
      }}
    </QueryState>
  )
}

export default function TestsPage() {
  const navigate = useNavigate()
  return (
    <>
      <PageHeader
        title="Hệ thống đề thi & bài kiểm tra"
        description="Tạo bài thi từ ngân hàng đề theo phân vùng, giao cho lớp hoặc gửi link + mã; hệ thống tự chấm theo đáp án đúng."
        actions={
          <>
            <Button variant="secondary" to="/app/question-bank">
              <Library className="size-4" strokeWidth={2} /> Ngân hàng đề
            </Button>
            <Button onClick={() => navigate('/app/tests/new')}>
              <Plus className="size-4" strokeWidth={2} /> Tạo đề thi mới
            </Button>
          </>
        }
      />
      <Reveal variant="app">
        <TestList />
      </Reveal>
    </>
  )
}
