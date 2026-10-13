import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { Bar, BarChart, CartesianGrid, LabelList, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import {
  ArrowLeft,
  BarChart3,
  ChevronRight,
  ClipboardCheck,
  Copy,
  FileCheck2,
  FileQuestion,
  FileSpreadsheet,
  Library,
  Link2,
  ListChecks,
  Lock,
  Pencil,
  Save,
  Settings2,
  Timer,
  Trash2,
  UserCheck,
  Users,
} from 'lucide-react'
import Tabs from '../../../components/ui/Tabs.jsx'
import Segmented from '../../../components/ui/Segmented.jsx'
import Button from '../../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../../components/ui/Badge.jsx'
import Modal from '../../../components/ui/Modal.jsx'
import StatCard from '../../../components/ui/StatCard.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Field, Input, Select } from '../../../components/ui/Field.jsx'
import DataTable from '../../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import TestFormModal from '../../../features/teacher/components/tests/TestFormModal.jsx'
import AttemptModal from '../../../features/teacher/components/tests/AttemptModal.jsx'
import QuestionPicker from '../../../features/teacher/components/tests/QuestionPicker.jsx'
import PaperEditor, { PaperSummary } from '../../../features/teacher/components/tests/PaperEditor.jsx'
import { paperBody, ruleRows, rulesBody, useTestPaper } from '../../../features/teacher/components/tests/useTestPaper.js'
import {
  useCreateShareLink,
  useDeleteTest,
  useDuplicateTest,
  useExportTestToGradebook,
  useAutoMatchAttempts,
  useGradebook,
  useRevokeShareLink,
  useSaveTestQuestions,
  useTest,
  useTestAttempts,
  useTestGradebookExports,
  useTestStats,
  useTestStatus,
} from '../../../features/teacher/api.js'
import { errorMessage } from '../../../lib/api.js'
import { ATTEMPT_STATUS, RESULT_VISIBILITY, SCORE_POLICY, TEST_STATUS } from '../../../lib/labels.js'
import { downloadFile } from '../../../lib/download.js'
import { date, dateTime, isoDate, points } from '../../../lib/format.js'

const TABS = [
  { value: 'paper', label: 'Đề thi', icon: FileQuestion },
  { value: 'share', label: 'Chia sẻ', icon: Link2 },
  { value: 'attempts', label: 'Bài làm', icon: Users },
  { value: 'stats', label: 'Thống kê', icon: BarChart3 },
]

const fail = (e) => toast.error(errorMessage(e))

/** Question list of the test as stored on the server (points as saved). */
const savedItems = (test) => test.questions.map((q) => ({ question: q.question, points: q.points }))

/** Editing the paper of a test nobody has started: pick questions from the bank, then order and points. */
function PaperEdit({ test, onDone }) {
  const paper = useTestPaper(savedItems(test), true)
  const [rules, setRules] = useState(() => ruleRows(test.rules))
  const [step, setStep] = useState('pick')
  const save = useSaveTestQuestions(test.summary.id)
  const submit = () =>
    save.mutate(
      { items: paperBody(paper.items), rules: rulesBody(rules) },
      { onSuccess: () => (toast.success('Đã lưu đề thi'), onDone()), onError: fail },
    )
  return (
    <Card>
      <CardHeader
        title="Sửa đề thi"
        icon={Pencil}
        subtitle={`${paper.items.length} câu · tổng ${points(paper.total)} điểm`}
        actions={
          <>
            <Button variant="secondary" size="sm" onClick={onDone}>
              <ArrowLeft className="size-4" strokeWidth={2} /> Huỷ
            </Button>
            <Button size="sm" onClick={submit} disabled={save.isPending || paper.invalidPoints}>
              <Save className="size-4" strokeWidth={2} /> Lưu đề
            </Button>
          </>
        }
      />
      <CardBody className="flex flex-col gap-4">
        <Segmented
          label="Bước sửa đề"
          value={step}
          onChange={setStep}
          options={[
            { value: 'pick', label: 'Chọn câu hỏi', icon: Library },
            { value: 'review', label: `Sắp xếp & điểm (${paper.items.length})`, icon: ListChecks },
          ]}
        />
        {step === 'pick' ? (
          <QuestionPicker paper={paper} rules={rules} setRules={setRules} />
        ) : (
          <>
            <PaperSummary paper={paper} editable />
            <PaperEditor paper={paper} />
          </>
        )}
      </CardBody>
    </Card>
  )
}

/** The paper as students see it (with the answer key for the teacher); editable until somebody starts the test. */
function PaperTab({ test }) {
  const [editing, setEditing] = useState(false)
  const paper = useTestPaper(savedItems(test), true)
  if (editing) return <PaperEdit test={test} onDone={() => setEditing(false)} />
  return (
    <Card>
      <CardHeader
        title="Đề thi"
        icon={FileCheck2}
        subtitle={
          test.editable
            ? 'Học viên thấy đề như dưới đây (không có đáp án). Chưa có ai làm nên còn sửa được.'
            : 'Đã có bài làm: đề được khoá để giữ đúng điểm. Muốn đổi câu, hãy nhân bản bài.'
        }
        actions={
          test.editable ? (
            <Button variant="solid" size="sm" onClick={() => setEditing(true)}>
              <Pencil className="size-4" strokeWidth={2} /> Sửa đề
            </Button>
          ) : (
            <Badge>
              <Lock className="size-3.5" strokeWidth={2} /> Đã khoá
            </Badge>
          )
        }
      />
      <CardBody className="flex flex-col gap-4">
        <PaperSummary paper={paper} editable={false} />
        <PaperEditor
          paper={paper}
          editable={false}
          emptyAction={
            test.editable && (
              <Button size="sm" onClick={() => setEditing(true)}>
                Chọn câu hỏi từ ngân hàng
              </Button>
            )
          }
        />
      </CardBody>
    </Card>
  )
}

function ShareTab({ test }) {
  const create = useCreateShareLink(test.summary.id)
  const revoke = useRevokeShareLink()
  const [passcode, setPasscode] = useState('')
  const [created, setCreated] = useState(null)
  if (test.summary.requiresLogin) {
    return (
      <Card>
        <CardBody className="text-sm text-ink-muted">
          Bài này chỉ dành cho học viên có tài khoản trong lớp <b className="text-ink">{test.summary.className}</b>: họ vào mục{' '}
          <b>Bài kiểm tra</b> để làm. Muốn cho người không có tài khoản làm bằng link, hãy tắt "Chỉ học viên đăng nhập" trong Cài đặt bài.
        </CardBody>
      </Card>
    )
  }
  const copy = (text) => navigator.clipboard?.writeText(text).then(() => toast.success('Đã sao chép'))
  return (
    <div className="grid grid-cols-1 gap-5 lg:grid-cols-2">
      <Card>
        <CardHeader title="Tạo link làm bài" subtitle="Người làm mở link, nhập mã và họ tên — không cần tài khoản." />
        <CardBody className="flex flex-col gap-3">
          <Field label="Mã làm bài" hint="Để trống để tạo mã 6 số ngẫu nhiên">
            {(id) => (
              <Input id={id} value={passcode} maxLength={12} onChange={(e) => setPasscode(e.target.value.replace(/[^A-Za-z0-9]/g, ''))} />
            )}
          </Field>
          <Button
            variant="solid"
            size="sm"
            disabled={create.isPending}
            onClick={() => create.mutate({ passcode }, { onSuccess: (r) => (setCreated(r), setPasscode('')), onError: fail })}
          >
            <Link2 className="size-4" strokeWidth={1.5} /> Tạo link
          </Button>
          {created && (
            <div className="flex flex-col gap-2 rounded-md border border-primary/30 bg-primary-soft/60 p-3 text-sm">
              <p className="font-medium text-primary">Lưu lại ngay — link và mã chỉ hiện một lần.</p>
              <div className="flex gap-2">
                <Input readOnly value={created.url} aria-label="Link làm bài" onFocus={(e) => e.target.select()} />
                <Button variant="secondary" size="icon" aria-label="Sao chép link" onClick={() => copy(created.url)}>
                  <Copy className="size-4" strokeWidth={1.5} />
                </Button>
              </div>
              <p>
                Mã làm bài: <span className="font-mono text-lg font-semibold tracking-widest">{created.passcode}</span>
              </p>
              <Button
                variant="ghost"
                size="sm"
                className="self-start"
                onClick={() => copy(`${test.summary.title}\nLink: ${created.url}\nMã làm bài: ${created.passcode}`)}
              >
                Sao chép tin nhắn gửi Zalo
              </Button>
            </div>
          )}
          {test.summary.status !== 'PUBLISHED' && (
            <p className="text-xs text-warning">Bài chưa phát hành: người làm chỉ vào được khi bạn bấm "Phát hành".</p>
          )}
        </CardBody>
      </Card>
      <Card>
        <CardHeader title="Link đang hoạt động" />
        {test.shareLinks.length === 0 ? (
          <p className="px-5 py-4 text-sm text-ink-muted">Chưa có link nào.</p>
        ) : (
          <ul className="divide-y divide-line">
            {test.shareLinks.map((l, i) => (
              <li key={l.id} className="flex items-center justify-between px-5 py-3 text-sm">
                <span>
                  Link #{i + 1} · tạo {dateTime(l.createdAt)}
                </span>
                <Button
                  variant="danger-ghost"
                  size="xs"
                  onClick={() => window.confirm('Thu hồi link? Người chưa làm sẽ không vào được nữa.') && revoke.mutate(l.id)}
                >
                  Thu hồi
                </Button>
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  )
}

function ExportModal({ test, open, onClose }) {
  const classIds = test.summary.classIds?.length ? test.summary.classIds : [test.summary.classId]
  const [classId, setClassId] = useState(classIds[0])
  const gradebook = useGradebook(classId)
  const exportScores = useExportTestToGradebook(test.summary.id)
  const exports = useTestGradebookExports(test.summary.id)
  const attempts = useTestAttempts(test.summary.id)
  // Column already holding this test in the chosen class: exporting again updates it
  const current = exports.data?.find((e) => e.classId === classId)
  const autoMatchedCount = attempts.data?.filter((a) => a.autoMatched).length ?? 0
  const [pickedComponent, setComponentId] = useState('')
  const [pickedName, setItemName] = useState(null)
  const componentId = pickedComponent || (current ? String(current.componentId) : '')
  const itemName = pickedName ?? current?.itemName ?? test.summary.title
  return (
    <Modal
      open={open}
      onClose={onClose}
      size="sm"
      title="Chuyển điểm vào bảng điểm"
      subtitle={`Lấy ${SCORE_POLICY[test.scorePolicy ?? 'HIGHEST'].toLowerCase()} của mỗi học viên (thang 10). Bài làm bằng link cần ghép học viên trước.`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button
            variant="solid"
            disabled={!componentId || exportScores.isPending}
            onClick={() =>
              exportScores.mutate(
                { componentId: Number(componentId), itemName, assessedOn: isoDate(new Date()) },
                {
                  onSuccess: (r) => {
                    const skipped = r.skippedTakers ? `, bỏ qua ${r.skippedTakers} bài chưa ghép học viên` : ''
                    toast.success(
                      r.updatedExisting
                        ? `Đã cập nhật ${r.exportedScores} điểm trong cột "${itemName}"${skipped}`
                        : `Đã chuyển ${r.exportedScores} điểm${skipped}`,
                    )
                    onClose()
                  },
                  onError: fail,
                },
              )
            }
          >
            Chuyển điểm
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-3">
        {classIds.length > 1 && (
          <Field label="Lớp">
            {(id) => (
              <Select
                id={id}
                value={classId}
                onChange={(e) => (setClassId(Number(e.target.value)), setComponentId(''), setItemName(null))}
              >
                {classIds.map((cid, i) => (
                  <option key={cid} value={cid}>
                    {test.summary.classNames?.[i] ?? `Lớp ${cid}`}
                  </option>
                ))}
              </Select>
            )}
          </Field>
        )}
        <Field label="Đầu điểm">
          {(id) => (
            <Select id={id} value={componentId} onChange={(e) => setComponentId(e.target.value)}>
              <option value="">— Chọn đầu điểm —</option>
              {gradebook.data?.components.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.componentName} ({points(c.weightPercent)}%)
                </option>
              ))}
            </Select>
          )}
        </Field>
        <Field label="Tên cột điểm">
          {(id) => <Input id={id} value={itemName} maxLength={100} onChange={(e) => setItemName(e.target.value)} />}
        </Field>
        {current && (
          <p className="rounded-2xl bg-[#f1f5f9] p-3 text-sm text-ink-muted">
            Đã chuyển vào cột "{current.itemName}" (đầu điểm {current.componentName})
            {current.exportedAt ? ` lúc ${dateTime(current.exportedAt)}` : ''}. Chuyển lại sẽ cập nhật cột này — điểm học viên có bài làm
            sẽ được ghi đè.
          </p>
        )}
        {autoMatchedCount > 0 && (
          <p className="rounded-2xl bg-[#f1f5f9] p-3 text-sm text-ink-muted">
            Có {autoMatchedCount} bài làm được tự ghép theo tên — kiểm tra ở tab Bài làm trước khi chuyển.
          </p>
        )}
      </div>
    </Modal>
  )
}

const duration = (seconds) => {
  if (seconds == null) return '—'
  const m = Math.floor(seconds / 60)
  return m ? `${m} phút ${seconds % 60 ? `${seconds % 60} giây` : ''}`.trim() : `${seconds} giây`
}

/** Taker name with the matched student (or "not matched yet") underneath, for link attempts. */
const takerCell = (a) => (
  <span className="flex flex-col">
    <span className="font-medium">{a.takerName}</span>
    {a.anonymous && (
      <span className="text-xs text-ink-muted">
        {a.studentName ? `→ ${a.studentName}${a.autoMatched ? ' (tự ghép)' : ''}` : 'Làm qua link, chưa ghép học viên'}
      </span>
    )}
  </span>
)

function AttemptsTab({ test }) {
  const attempts = useTestAttempts(test.summary.id)
  const [selected, setSelected] = useState(null)
  const [exporting, setExporting] = useState(false)
  const autoMatch = useAutoMatchAttempts(test.summary.id)
  const exportExcel = () =>
    downloadFile(`/teacher/tests/${test.summary.id}/attempts/export`, { fallbackName: 'ket-qua.xlsx' }).catch((e) => toast.error(e.message))
  const hasClass = !!test.summary.classId || test.summary.classIds?.length > 0
  const canAutoMatch = hasClass && attempts.data?.some((a) => a.anonymous && !a.studentName && a.status === 'GRADED')
  const runAutoMatch = () =>
    autoMatch.mutate(undefined, {
      onSuccess: (r) =>
        toast.success(
          `Đã ghép ${r.matched} bài làm${r.unmatched ? ` · ${r.unmatched} bài chưa khớp tên, ghép tay trong từng bài` : ''}`,
        ),
      onError: fail,
    })
  return (
    <Card>
      <CardHeader
        title="Bài làm"
        actions={
          <>
            {canAutoMatch && (
              <Button variant="secondary" size="sm" onClick={runAutoMatch} disabled={autoMatch.isPending}>
                <UserCheck className="size-4" strokeWidth={1.5} /> Ghép tự động
              </Button>
            )}
            <Button variant="secondary" size="sm" onClick={exportExcel} disabled={!test.summary.attemptCount}>
              <FileSpreadsheet className="size-4" strokeWidth={1.5} /> Xuất Excel
            </Button>
            {hasClass && (
              <Button variant="secondary" size="sm" onClick={() => setExporting(true)}>
                <ListChecks className="size-4" strokeWidth={1.5} /> Chuyển điểm vào bảng điểm
              </Button>
            )}
          </>
        }
      />
      <QueryState query={attempts}>
        {(list) => {
          return (
            <>
              <DataTable
                rows={list}
                onRowClick={(a) => setSelected(a.id)}
                mobileTitle={takerCell}
                empty={<EmptyState icon={Users} title="Chưa có ai làm bài" />}
                columns={[
                  { key: 'taker', header: 'Người làm', hideOnMobile: true, render: takerCell },
                  { key: 'submitted', header: 'Nộp lúc', render: (a) => (a.submittedAt ? dateTime(a.submittedAt) : '—') },
                  { key: 'duration', header: 'Thời gian làm', render: (a) => duration(a.durationSeconds) },
                  { key: 'correct', header: 'Số câu đúng', render: (a) => (a.submittedAt ? `${a.correctCount}/${a.questionCount}` : '—') },
                  { key: 'score', header: 'Điểm', render: (a) => `${points(a.totalScore)} / ${points(a.maxScore)}` },
                  {
                    key: 'score10',
                    header: 'Thang 10',
                    className: 'text-right',
                    render: (a) => <span className="font-semibold">{points(a.scoreOutOf10)}</span>,
                  },
                  {
                    key: 'status',
                    header: 'Trạng thái',
                    render: (a) => <StatusBadge status={ATTEMPT_STATUS[a.status]} />,
                  },
                ]}
              />
            </>
          )
        }}
      </QueryState>
      <AttemptModal attemptId={selected} onClose={() => setSelected(null)} />
      {exporting && <ExportModal test={test} open onClose={() => setExporting(false)} />}
    </Card>
  )
}

const BUCKET_LABELS = Array.from({ length: 10 }, (_, i) => `${i}–${i + 1}`)

/** Graded attempts per score band out of 10 (one series: indigo bars, value on the cap, tooltip on hover). */
function ScoreDistribution({ buckets }) {
  const rows = buckets.map((count, i) => ({ band: BUCKET_LABELS[i], count }))
  return (
    <>
      <div className="h-64 w-full" role="img" aria-label="Biểu đồ phổ điểm theo thang 10">
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={rows} margin={{ top: 20, right: 4, left: -24, bottom: 0 }} barCategoryGap={2}>
            <CartesianGrid stroke="var(--color-line)" vertical={false} />
            <XAxis dataKey="band" tick={{ fontSize: 12, fill: 'var(--color-ink-muted)' }} axisLine={false} tickLine={false} interval={0} />
            <YAxis allowDecimals={false} tick={{ fontSize: 12, fill: 'var(--color-ink-muted)' }} axisLine={false} tickLine={false} />
            <Tooltip
              cursor={{ fill: 'var(--color-primary-soft)', opacity: 0.6 }}
              formatter={(value) => [`${value} bài`, 'Số bài']}
              labelFormatter={(band) => `Điểm ${band}`}
            />
            <Bar dataKey="count" fill="var(--color-primary)" radius={[4, 4, 0, 0]} maxBarSize={24}>
              <LabelList
                dataKey="count"
                position="top"
                formatter={(v) => (v ? v : '')}
                style={{ fontSize: 12, fill: 'var(--color-ink)', fontWeight: 700 }}
              />
            </Bar>
          </BarChart>
        </ResponsiveContainer>
      </div>
      <table className="sr-only">
        <caption>Phổ điểm</caption>
        <tbody>
          {rows.map((r) => (
            <tr key={r.band}>
              <th scope="row">Điểm {r.band}</th>
              <td>{r.count} bài</td>
            </tr>
          ))}
        </tbody>
      </table>
    </>
  )
}

function StatsTab({ test }) {
  const stats = useTestStats(test.summary.id)
  return (
    <QueryState query={stats}>
      {(s) => (
        <div className="flex flex-col gap-5">
          <div className="grid grid-cols-2 gap-5 lg:grid-cols-4">
            <StatCard
              label="Hoàn thành"
              value={s.completionPercent != null ? `${s.completionPercent}%` : `${s.attempts} bài`}
              progress={s.completionPercent ?? undefined}
              hint={
                s.assignedStudents
                  ? `${s.submittedStudents}/${s.assignedStudents} học viên đã nộp`
                  : `${s.graded} bài đã nộp`
              }
            />
            <StatCard label="Điểm TB (/10)" value={points(s.averageOutOf10)} tone="info" />
            <StatCard label="Cao nhất" value={points(s.highestOutOf10)} tone="success" />
            <StatCard label="Thấp nhất" value={points(s.lowestOutOf10)} tone="warning" />
          </div>
          <Card>
            <CardHeader title="Phổ điểm" subtitle="Số bài đã chấm theo từng khoảng điểm (thang 10)" icon={BarChart3} />
            <CardBody>
              {s.graded ? (
                <ScoreDistribution buckets={s.scoreDistribution ?? []} />
              ) : (
                <EmptyState icon={BarChart3} title="Chưa có bài đã chấm" description="Phổ điểm hiện khi có bài làm được chấm xong." />
              )}
            </CardBody>
          </Card>
          <Card>
            <CardHeader title="Theo từng câu" subtitle="Câu có tỉ lệ đúng thấp là chỗ cần giảng lại; ô xanh là đáp án đúng" />
            <DataTable
              rows={s.questions}
              rowKey="number"
              mobileTitle={(q) => `Câu ${q.number}`}
              empty={<EmptyState title="Chưa có số liệu" />}
              columns={[
                { key: 'number', header: 'Câu', hideOnMobile: true },
                { key: 'content', header: 'Nội dung', render: (q) => <span className="line-clamp-2">{q.content}</span> },
                {
                  key: 'choices',
                  header: 'Phương án được chọn',
                  render: (q) => (
                    <span className="flex flex-wrap gap-1">
                      {q.choices.map((c) => (
                        <Badge key={c.choiceId} tone={c.correct ? 'success' : c.count ? 'neutral' : 'neutral'}>
                          {c.label}: {c.count}
                        </Badge>
                      ))}
                    </span>
                  ),
                },
                {
                  key: 'rate',
                  header: 'Tỉ lệ đúng',
                  render: (q) => {
                    const rate = s.attempts ? Math.round((q.correct / s.attempts) * 100) : 0
                    return (
                      <div className="flex items-center gap-2">
                        <div className="h-1.5 w-24 overflow-hidden rounded-full bg-app">
                          <div
                            className={`h-full ${rate < 50 ? 'bg-danger' : rate < 80 ? 'bg-warning' : 'bg-success'}`}
                            style={{ width: `${rate}%` }}
                          />
                        </div>
                        <span className="text-xs">{rate}%</span>
                      </div>
                    )
                  },
                },
                {
                  key: 'avg',
                  header: 'Điểm TB',
                  className: 'text-right',
                  render: (q) => `${points(q.averagePoints)} / ${points(q.points)}`,
                },
              ]}
            />
          </Card>
        </div>
      )}
    </QueryState>
  )
}

/** Confirms deleting a test and spells out what happens to its attempts and links; offers closing instead. */
function DeleteTestModal({ test, open, deleting, onClose, onDelete, onCloseTest }) {
  const count = test.summary.attemptCount
  return (
    <Modal
      open={open}
      onClose={onClose}
      size="sm"
      title={`Xoá bài "${test.summary.title}"?`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="danger" disabled={deleting} onClick={onDelete}>
            Xoá bài
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-3 text-sm text-ink-muted">
        {count > 0 ? (
          <p>
            {count} bài làm sẽ không còn hiện với học viên và link làm bài bị thu hồi. Cột điểm đã chuyển vào bảng điểm vẫn giữ nguyên.
          </p>
        ) : (
          <p>Bài chưa có bài làm nào. Link làm bài (nếu có) sẽ bị thu hồi.</p>
        )}
        {count > 0 && test.summary.status === 'PUBLISHED' && (
          <div className="flex flex-col items-start gap-2 rounded-2xl bg-[#f1f5f9] p-3">
            <p>Chỉ muốn dừng nhận bài? Đóng bài thay vì xoá.</p>
            <Button variant="soft" size="sm" onClick={onCloseTest}>
              Đóng bài thay vì xoá
            </Button>
          </div>
        )}
      </div>
    </Modal>
  )
}

export default function TestDetailPage() {
  const { testId } = useParams()
  const test = useTest(testId)
  const setStatus = useTestStatus(testId)
  const duplicate = useDuplicateTest()
  const remove = useDeleteTest()
  const navigate = useNavigate()
  const [tab, setTab] = useState('paper')
  const [editing, setEditing] = useState(false)
  const [deleting, setDeleting] = useState(false)

  const changeStatus = (status, message) => setStatus.mutate(status, { onSuccess: () => toast.success(message), onError: fail })

  return (
    <QueryState query={test}>
      {(t) => (
        <>
          <nav aria-label="Đường dẫn" className="mb-4 flex flex-wrap items-center gap-2 text-sm text-ink-muted">
            <Link to="/app/tests" className="inline-flex min-h-11 items-center gap-1.5 hover:text-primary md:min-h-0">
              <ClipboardCheck className="size-4" strokeWidth={1.75} /> Bài kiểm tra & đề thi
            </Link>
            <ChevronRight className="size-4" strokeWidth={1.75} />
            <span className="font-semibold text-ink">{t.summary.title}</span>
          </nav>
          <Reveal variant="app" className="surface mb-6 rounded-3xl p-5 md:p-7">
            <div className="flex flex-col gap-5 xl:flex-row xl:items-center xl:justify-between">
              <div className="flex min-w-0 gap-4">
                <span className="hidden size-14 shrink-0 items-center justify-center rounded-2xl bg-primary-soft text-primary sm:inline-flex">
                  <ClipboardCheck className="size-7" strokeWidth={1.6} />
                </span>
                <div className="min-w-0">
                  <h1 className="text-[1.625rem] leading-tight font-extrabold tracking-tight text-ink md:text-[2rem]">{t.summary.title}</h1>
                  <div className="mt-2 flex flex-wrap items-center gap-2">
                    <StatusBadge status={TEST_STATUS[t.summary.status]} />
                    {(t.summary.classNames?.length ? t.summary.classNames : [t.summary.className ?? 'Làm bằng link']).map((name) => (
                      <Badge key={name} tone="primary">
                        {name}
                      </Badge>
                    ))}
                    <Badge>
                      <Timer className="size-3.5" strokeWidth={2} />
                      {t.summary.durationMinutes ? `${t.summary.durationMinutes} phút` : 'Không giới hạn'}
                    </Badge>
                    <Badge>
                      {t.summary.questionCount} câu · {points(t.summary.maxScore)} điểm
                    </Badge>
                    {t.summary.closesAt && <Badge tone="warning">Đóng {date(t.summary.closesAt)}</Badge>}
                    {t.summary.missingAnswerCount > 0 && <Badge tone="accent">{t.summary.missingAnswerCount} câu thiếu đáp án</Badge>}
                  </div>
                  <p className="mt-2 text-sm text-ink-muted">
                    {[
                      RESULT_VISIBILITY[t.resultVisibility],
                      `Điểm vào bảng điểm: ${SCORE_POLICY[t.scorePolicy ?? 'HIGHEST'].toLowerCase()}`,
                      t.shuffleQuestions && 'Trộn câu hỏi',
                      t.shuffleChoices && 'Trộn đáp án',
                    ]
                      .filter(Boolean)
                      .join(' · ')}
                  </p>
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-2 xl:shrink-0">
                <Button variant="secondary" size="sm" onClick={() => setEditing(true)}>
                  <Settings2 className="size-4" strokeWidth={2} /> Cài đặt
                </Button>
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() => duplicate.mutate(t.summary.id, { onSuccess: (c) => navigate(`/app/tests/${c.summary.id}`) })}
                >
                  <Copy className="size-4" strokeWidth={2} /> Nhân bản
                </Button>
                {t.summary.status === 'PUBLISHED' ? (
                  <Button variant="soft" size="sm" onClick={() => changeStatus('CLOSED', 'Đã đóng bài')}>
                    Đóng bài
                  </Button>
                ) : (
                  <Button
                    size="sm"
                    disabled={!t.summary.questionCount || t.summary.missingAnswerCount > 0}
                    title={t.summary.missingAnswerCount > 0 ? 'Còn câu thiếu đáp án đúng' : undefined}
                    onClick={() =>
                      changeStatus('PUBLISHED', t.summary.classIds?.length ? 'Đã phát hành và báo cho học viên lớp' : 'Đã phát hành bài')
                    }
                  >
                    {t.summary.status === 'CLOSED' ? 'Mở lại' : 'Phát hành'}
                  </Button>
                )}
                <Button
                  variant="danger-ghost"
                  size="icon"
                  aria-label="Xoá bài"
                  onClick={() => setDeleting(true)}
                >
                  <Trash2 className="size-4" strokeWidth={2} />
                </Button>
              </div>
            </div>
          </Reveal>
          <Tabs
            tabs={TABS.map((x) => (x.value === 'attempts' ? { ...x, count: t.summary.attemptCount || null } : x))}
            value={tab}
            onChange={setTab}
            className="mb-5"
          />
          <Reveal variant="app">
            {tab === 'paper' && <PaperTab key={t.questions.map((q) => `${q.question.id}:${q.points}:${q.question.hasAnswer}`).join(',') + t.editable} test={t} />}
            {tab === 'share' && <ShareTab test={t} />}
            {tab === 'attempts' && <AttemptsTab test={t} />}
            {tab === 'stats' && <StatsTab test={t} />}
          </Reveal>
          <TestFormModal open={editing} test={t} onClose={() => setEditing(false)} />
          <DeleteTestModal
            test={t}
            open={deleting}
            deleting={remove.isPending}
            onClose={() => setDeleting(false)}
            onDelete={() => remove.mutate(t.summary.id, { onSuccess: () => navigate('/app/tests'), onError: fail })}
            onCloseTest={() => (changeStatus('CLOSED', 'Đã đóng bài'), setDeleting(false))}
          />
        </>
      )}
    </QueryState>
  )
}
