import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { Banknote, BellRing, CircleCheck, ClipboardList, FileSpreadsheet, FileText, Hourglass, ReceiptText, Send, Users } from 'lucide-react'
import PageHeader from '../../../components/ui/PageHeader.jsx'
import Tabs from '../../../components/ui/Tabs.jsx'
import Button from '../../../components/ui/Button.jsx'
import StatCard from '../../../components/ui/StatCard.jsx'
import Avatar from '../../../components/ui/Avatar.jsx'
import Badge, { StatusBadge } from '../../../components/ui/Badge.jsx'
import { Card } from '../../../components/ui/Card.jsx'
import { Select } from '../../../components/ui/Field.jsx'
import DataTable from '../../../components/ui/DataTable.jsx'
import ConfirmDialog from '../../../components/ui/ConfirmDialog.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../../components/ui/Reveal.jsx'
import GenerateInvoicesModal from '../../../features/teacher/components/GenerateInvoicesModal.jsx'
import InvoiceDetailModal from '../../../features/teacher/components/InvoiceDetailModal.jsx'
import EnrollmentTuitionModal from '../../../features/teacher/components/EnrollmentTuitionModal.jsx'
import { useClasses, useInvoiceSummary, useInvoices, useIssueDrafts, useStudentTuition } from '../../../features/teacher/api.js'
import { invoiceBadge } from '../../../lib/labels.js'
import { date, FEE_MODEL_LABELS, money, monthLabel, recentMonths } from '../../../lib/format.js'
import { errorMessage } from '../../../lib/api.js'
import { downloadFile } from '../../../lib/download.js'

const FILTERS = [
  { value: 'all', label: 'Tất cả' },
  { value: 'DRAFT', label: 'Nháp' },
  { value: 'unpaid', label: 'Chưa đóng' },
  { value: 'overdue', label: 'Quá hạn' },
  { value: 'PAID', label: 'Đã đóng' },
]

// Next month and the 12 months before it, newest first ('yyyy-MM')
const MONTHS = recentMonths(13, 1)

const VIEWS = [
  { value: 'invoices', label: 'Phiếu học phí', icon: FileText },
  { value: 'students', label: 'Theo học viên', icon: Users },
]

/** Every current student with their own fee, increases/discounts, pending +/- sessions and prepaid balance. */
function StudentTuitionView({ classId }) {
  const rows = useStudentTuition(classId || null)
  const [entry, setEntry] = useState(null)
  return (
    <Reveal variant="app">
      <Card>
        <QueryState query={rows}>
          {(list) => (
            <DataTable
              rows={list}
              rowKey="enrollmentId"
              onRowClick={(r) =>
                setEntry({
                  enrollmentId: r.enrollmentId,
                  displayName: r.studentName,
                })
              }
              mobileTitle={(r) => `${r.studentName} · ${r.className}`}
              empty={<EmptyState icon={Users} title="Chưa có học viên" description="Thêm học viên vào lớp để thiết lập học phí riêng." />}
              columns={[
                {
                  key: 'studentName',
                  header: 'Học viên',
                  hideOnMobile: true,
                  render: (r) => <span className="font-medium">{r.studentName}</span>,
                },
                { key: 'className', header: 'Lớp', hideOnMobile: true },
                {
                  key: 'feeModel',
                  header: 'Cách tính',
                  render: (r) => FEE_MODEL_LABELS[r.feeModel] ?? '—',
                },
                {
                  key: 'fee',
                  header: 'Học phí',
                  className: 'text-right',
                  render: (r) =>
                    r.customFee ? (
                      <span className="inline-flex flex-col items-end">
                        <span className="font-semibold text-primary">{money(r.effectiveFeeAmount)}</span>
                        <span className="text-xs text-ink-muted line-through">{money(r.classFeeAmount)}</span>
                      </span>
                    ) : (
                      money(r.effectiveFeeAmount)
                    ),
                },
                {
                  key: 'changes',
                  header: 'Tăng / giảm / buổi',
                  render: (r) => (
                    <div className="flex flex-wrap gap-1">
                      {r.activeSurcharges > 0 && <Badge tone="warning">{r.activeSurcharges} khoản tăng</Badge>}
                      {r.activeDiscounts > 0 && <Badge tone="success">{r.activeDiscounts} khoản giảm</Badge>}
                      {r.pendingAdjustmentSessions !== 0 && (
                        <Badge tone="info">
                          {r.pendingAdjustmentSessions > 0 ? `+${r.pendingAdjustmentSessions}` : r.pendingAdjustmentSessions} buổi chờ tính
                        </Badge>
                      )}
                      {r.prepaidRemainingSessions != null && (
                        <Badge tone={r.prepaidRemainingSessions <= 0 ? 'danger' : r.prepaidRemainingSessions <= 2 ? 'warning' : 'primary'}>
                          {r.prepaidRemainingSessions < 0
                            ? `Nợ ${-r.prepaidRemainingSessions} buổi`
                            : `Còn ${r.prepaidRemainingSessions} buổi`}
                        </Badge>
                      )}
                      {!r.activeSurcharges && !r.activeDiscounts && !r.pendingAdjustmentSessions && r.prepaidRemainingSessions == null && (
                        <span className="text-ink-muted">—</span>
                      )}
                    </div>
                  ),
                },
                {
                  key: 'unpaid',
                  header: 'Chưa đóng',
                  className: 'text-right',
                  render: (r) => (r.unpaidAmount ? <span className="font-medium text-danger">{money(r.unpaidAmount)}</span> : '—'),
                },
                {
                  key: 'action',
                  header: '',
                  className: 'text-right',
                  render: (r) => (
                    <Button
                      variant="ghost"
                      size="xs"
                      onClick={(e) => (
                        e.stopPropagation(),
                        setEntry({
                          enrollmentId: r.enrollmentId,
                          displayName: r.studentName,
                        })
                      )}
                    >
                      Điều chỉnh
                    </Button>
                  ),
                },
              ]}
            />
          )}
        </QueryState>
      </Card>
      <EnrollmentTuitionModal entry={entry} onClose={() => setEntry(null)} />
    </Reveal>
  )
}

export default function TuitionPage() {
  const [params, setParams] = useSearchParams()
  const view = params.get('view') ?? 'invoices'
  const filter = params.get('filter') ?? 'all'
  const [classId, setClassId] = useState('')
  // Collection month 'yyyy-MM' ('' = every period)
  const [month, setMonth] = useState('')
  const [generating, setGenerating] = useState(false)
  const [selected, setSelected] = useState(null)
  const classes = useClasses()
  const monthParam = month ? `${month}-01` : undefined
  const invoices = useInvoices({ ...(classId ? { classId } : {}), ...(monthParam ? { month: monthParam } : {}) })
  const summary = useInvoiceSummary({ month: monthParam, ...(classId ? { classId } : {}) }, !!month)
  const issueDrafts = useIssueDrafts()
  const [confirmIssue, setConfirmIssue] = useState(false)

  const issueAll = () =>
    issueDrafts.mutate(classId || null, {
      onSuccess: (r) => {
        toast.success(`Đã phát hành ${r.issued} phiếu`)
        setConfirmIssue(false)
      },
      onError: (e) => toast.error(errorMessage(e)),
    })

  const apply = (list) =>
    list.filter((i) => {
      if (filter === 'all') return i.status !== 'VOID'
      if (filter === 'unpaid') return ['ISSUED', 'PARTIALLY_PAID'].includes(i.status)
      if (filter === 'overdue') return i.overdue
      return i.status === filter
    })

  const all = invoices.data ?? []
  const drafts = all.filter((i) => i.status === 'DRAFT').length
  // With a month selected the cards come from the server summary of that collection period
  const sum = month ? summary.data : null
  const local = {
    billedAmount: all.filter((i) => !['DRAFT', 'VOID'].includes(i.status)).reduce((s, i) => s + i.totalAmount, 0),
    receivedAmount: all.reduce((s, i) => s + i.paidAmount, 0),
    unpaidAmount: all.filter((i) => ['ISSUED', 'PARTIALLY_PAID'].includes(i.status)).reduce((s, i) => s + i.remainingAmount, 0),
    unpaidCount: all.filter((i) => ['ISSUED', 'PARTIALLY_PAID'].includes(i.status)).length,
    overdueAmount: all.filter((i) => i.overdue).reduce((s, i) => s + i.remainingAmount, 0),
    overdueCount: all.filter((i) => i.overdue).length,
    invoiceCount: all.filter((i) => !['DRAFT', 'VOID'].includes(i.status)).length,
    draftCount: drafts,
  }
  const cards = sum ?? local
  const collectedPercent = sum ? sum.collectedPercent : cards.billedAmount ? (cards.receivedAmount / cards.billedAmount) * 100 : 0
  const periodLabel = month ? monthLabel(month) : 'mọi kỳ'

  return (
    <>
      <PageHeader
        eyebrow="Học phí & VietQR"
        icon={Banknote}
        title="Quản lý học phí & thu chi"
        description="Lập phiếu theo kỳ từ điểm danh, phát hành cho học viên, ghi nhận thanh toán và in phiếu thu kèm VietQR."
        actions={
          <>
            {drafts > 0 && (
              <Button variant="secondary" size="sm" onClick={() => setConfirmIssue(true)}>
                <Send className="size-4" strokeWidth={1.5} /> Phát hành {drafts} phiếu nháp
              </Button>
            )}
            <Button
              variant="secondary"
              size="sm"
              onClick={() =>
                downloadFile('/teacher/invoices/export', { params: classId ? { classId } : {}, fallbackName: 'hoc-phi.xlsx' }).catch((e) =>
                  toast.error(e.message),
                )
              }
            >
              <FileSpreadsheet className="size-4" strokeWidth={1.5} /> Xuất Excel
            </Button>
            <Button onClick={() => setGenerating(true)}>
              <ClipboardList className="size-4" strokeWidth={2} /> Lập phiếu học phí kỳ mới
            </Button>
          </>
        }
      />
      <RevealGroup className="mb-6 grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <RevealItem variant="app">
          <StatCard
            edge
            label="Tổng phải thu"
            value={money(cards.billedAmount)}
            icon={ReceiptText}
            hint={`${cards.invoiceCount} phiếu đã phát hành · ${periodLabel}`}
          />
        </RevealItem>
        <RevealItem variant="app">
          <StatCard
            edge
            label="Đã thu thành công"
            value={money(cards.receivedAmount)}
            icon={CircleCheck}
            tone="success"
            progress={collectedPercent}
            hint={`Đạt ${Math.round(collectedPercent)}%`}
          />
        </RevealItem>
        <RevealItem variant="app">
          <StatCard
            edge
            label="Chưa thanh toán"
            value={money(cards.unpaidAmount)}
            icon={Hourglass}
            tone="warning"
            hint={`${cards.unpaidCount} phiếu · ${cards.draftCount} phiếu nháp chưa phát hành`}
          />
        </RevealItem>
        <RevealItem variant="app">
          <StatCard
            edge
            label="Quá hạn cần thu"
            value={money(cards.overdueAmount)}
            icon={BellRing}
            tone="danger"
            hint={`${cards.overdueCount} phiếu quá hạn`}
          />
        </RevealItem>
      </RevealGroup>
      <div className="mb-4 flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        <div className="flex flex-col gap-3 xl:flex-row">
          <Tabs tabs={VIEWS} value={view} onChange={(v) => setParams(v === 'invoices' ? {} : { view: v })} />
          {view === 'invoices' && <Tabs tabs={FILTERS} value={filter} onChange={(v) => setParams(v === 'all' ? {} : { filter: v })} />}
        </div>
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:w-[30rem]">
          {view === 'invoices' && (
            <Select value={month} onChange={(e) => setMonth(e.target.value)} aria-label="Kỳ thu">
              <option value="">Mọi kỳ thu</option>
              {MONTHS.map((m) => (
                <option key={m} value={m}>
                  Kỳ thu {monthLabel(m)}
                </option>
              ))}
            </Select>
          )}
          <Select
            value={classId}
            onChange={(e) => setClassId(e.target.value)}
            aria-label="Lọc theo lớp"
            className={view === 'invoices' ? '' : 'sm:col-start-2'}
          >
            <option value="">Tất cả lớp</option>
            {classes.data?.map((c) => (
              <option key={c.id} value={c.id}>
                {c.className}
              </option>
            ))}
          </Select>
        </div>
      </div>
      {view === 'students' && <StudentTuitionView classId={classId} />}
      {view === 'invoices' && (
        <Reveal variant="app">
          <Card>
            <QueryState query={invoices}>
              {(list) => (
                <DataTable
                  rows={apply(list)}
                  onRowClick={(i) => setSelected(i.id)}
                  mobileTitle={(i) => `${i.studentName} · ${i.className}`}
                  empty={
                    <EmptyState
                      icon={Banknote}
                      title="Không có phiếu nào"
                      description="Lập phiếu theo kỳ để hệ thống tính học phí từ điểm danh."
                    />
                  }
                  columns={[
                    {
                      key: 'invoiceNumber',
                      header: 'Mã phiếu',
                      render: (i) => (
                        <span className="inline-flex items-center gap-2 text-xs font-bold text-primary">
                          <span className={`size-2 rounded-full ${i.overdue ? 'bg-danger' : i.status === 'PAID' ? 'bg-success' : 'bg-warning'}`} />
                          {i.invoiceNumber}
                        </span>
                      ),
                    },
                    {
                      key: 'studentName',
                      header: 'Học viên & lớp',
                      hideOnMobile: true,
                      render: (i) => (
                        <div className="flex items-center gap-3">
                          <Avatar name={i.studentName} size="sm" />
                          <span>
                            <span className="block font-bold">{i.studentName}</span>
                            <span className="text-xs text-ink-muted">{i.className}</span>
                          </span>
                        </div>
                      ),
                    },
                    {
                      key: 'period',
                      header: 'Kỳ',
                      render: (i) => `${date(i.periodStart)} – ${date(i.periodEnd)}`,
                    },
                    {
                      key: 'dueDate',
                      header: 'Hạn đóng',
                      render: (i) => <span className={i.overdue ? 'font-medium text-danger' : ''}>{date(i.dueDate)}</span>,
                    },
                    {
                      key: 'totalAmount',
                      header: 'Phải đóng',
                      className: 'text-right',
                      render: (i) => (
                        <span className="inline-flex flex-col items-end">
                          <span className="font-bold">{money(i.totalAmount)}</span>
                          {i.earlyPayableAmount != null && (
                            <span className="text-xs font-semibold text-success">
                              Đóng sớm: {money(i.earlyPayableAmount)} đến {date(i.earlyDiscountUntil)}
                            </span>
                          )}
                        </span>
                      ),
                    },
                    {
                      key: 'remainingAmount',
                      header: 'Còn lại',
                      className: 'text-right',
                      render: (i) => <span className="font-medium">{money(i.remainingAmount)}</span>,
                    },
                    {
                      key: 'status',
                      header: 'Trạng thái',
                      render: (i) => <StatusBadge status={invoiceBadge(i)} />,
                    },
                  ]}
                />
              )}
            </QueryState>
          </Card>
        </Reveal>
      )}
      <GenerateInvoicesModal open={generating} onClose={() => setGenerating(false)} defaultClassId={classId || undefined} />
      <InvoiceDetailModal invoiceId={selected} onClose={() => setSelected(null)} />
      <ConfirmDialog
        open={confirmIssue}
        onClose={() => setConfirmIssue(false)}
        tone="primary"
        title={`Phát hành ${drafts} phiếu nháp?`}
        description="Học viên có tài khoản nhận thông báo; học viên không tài khoản cần bạn gửi tin nhắn/PDF."
        confirmLabel="Phát hành"
        pending={issueDrafts.isPending}
        onConfirm={issueAll}
      />
    </>
  )
}
