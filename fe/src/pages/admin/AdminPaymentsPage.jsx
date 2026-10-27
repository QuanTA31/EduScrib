import { useState } from 'react'
import { toast } from 'sonner'
import { Download, Receipt, Settings2, Webhook } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge from '../../components/ui/Badge.jsx'
import Tabs from '../../components/ui/Tabs.jsx'
import { Card } from '../../components/ui/Card.jsx'
import { Select } from '../../components/ui/Field.jsx'
import DataTable from '../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useConfirmPayment, useConfirmSystemPayosWebhook, useRejectPayment, useSubscriptionPayments } from '../../features/admin/api.js'
import { errorMessage } from '../../lib/api.js'
import { downloadFile } from '../../lib/download.js'
import { date, dateTime, money, recentMonths } from '../../lib/format.js'
import { PLAN_PAYMENT_METHOD } from '../../lib/labels.js'

const STATUS = {
  PENDING: { label: 'Chờ xác nhận', tone: 'warning' },
  CONFIRMED: { label: 'Đã xác nhận', tone: 'success' },
  FAILED: { label: 'Không thành công', tone: 'neutral' },
  REFUNDED: { label: 'Đã hoàn', tone: 'info' },
}
const fail = (e) => toast.error(errorMessage(e))
// This month and the 11 before it ('yyyy-MM')
const MONTHS = recentMonths(12)

/** Teachers' plan purchases: check the bank statement for the transfer reference, then confirm. */
export default function AdminPaymentsPage() {
  const [tab, setTab] = useState('pending')
  const [status, setStatus] = useState('')
  const [month, setMonth] = useState('')
  const filters = { ...(status ? { status } : {}), ...(month ? { month: `${month}-01` } : {}) }
  const payments = useSubscriptionPayments(tab === 'pending' ? { pendingOnly: true } : { pendingOnly: false, ...filters })
  const confirm = useConfirmPayment()
  const reject = useRejectPayment()
  const confirmWebhook = useConfirmSystemPayosWebhook()
  const verifyWebhook = () =>
    confirmWebhook.mutate(null, {
      onSuccess: (r) => (r.confirmed ? toast.success : toast.error)(r.message, { description: r.webhookUrl }),
      onError: fail,
    })
  return (
    <>
      <PageHeader
        icon={Receipt}
        eyebrow="Quản trị hệ thống"
        title="Thanh toán & đối soát"
        description="Thanh toán qua PayOS được kích hoạt tự động. Chuyển khoản tay: đối chiếu sao kê theo nội dung (ES…), rồi xác nhận để kích hoạt hoặc gia hạn gói."
        actions={
          <div className="flex flex-col gap-2 sm:flex-row">
            <Button variant="secondary" size="sm" onClick={verifyWebhook} disabled={confirmWebhook.isPending}>
              <Webhook className="size-4" strokeWidth={1.75} /> Xác minh webhook PayOS
            </Button>
            <Button variant="secondary" size="sm" to="/admin/payment-settings">
              <Settings2 className="size-4" strokeWidth={1.75} /> Cài đặt thanh toán
            </Button>
            <Button
              variant="secondary"
              size="sm"
              onClick={() =>
                downloadFile('/admin/subscription-payments/export', {
                  params: tab === 'pending' ? { status: 'PENDING' } : filters,
                  fallbackName: 'thanh-toan-goi.xlsx',
                }).catch((e) => toast.error(e.message))
              }
            >
              <Download className="size-4" strokeWidth={1.75} /> Xuất Excel
            </Button>
          </div>
        }
      />
      <Tabs
        tabs={[
          { value: 'pending', label: 'Chờ xác nhận' },
          { value: 'all', label: 'Tất cả' },
        ]}
        value={tab}
        onChange={setTab}
        className="mb-5"
      />
      {tab === 'all' && (
        <div className="mb-5 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:w-[32rem]">
          <Select value={status} onChange={(e) => setStatus(e.target.value)} aria-label="Lọc trạng thái thanh toán">
            <option value="">Mọi trạng thái</option>
            {Object.entries(STATUS).map(([value, s]) => (
              <option key={value} value={value}>
                {s.label}
              </option>
            ))}
          </Select>
          <Select value={month} onChange={(e) => setMonth(e.target.value)} aria-label="Lọc theo tháng yêu cầu">
            <option value="">Mọi tháng</option>
            {MONTHS.map((m) => (
              <option key={m} value={m}>
                Tháng {m.slice(5)}/{m.slice(0, 4)}
              </option>
            ))}
          </Select>
        </div>
      )}
      <Reveal variant="app">
        <Card>
          <QueryState query={payments}>
            {(list) => (
              <DataTable
                rows={list}
                mobileTitle={(p) => p.teacherName}
                empty={<EmptyState icon={Receipt} title={tab === 'pending' ? 'Không có yêu cầu chờ xác nhận' : 'Chưa có thanh toán'} />}
                columns={[
                  {
                    key: 'teacher',
                    header: 'Giáo viên',
                    hideOnMobile: true,
                    render: (p) => (
                      <span className="flex flex-col items-start">
                        <span className="font-medium">{p.teacherName}</span>
                        <span className="text-xs text-ink-muted">{p.teacherEmail}</span>
                      </span>
                    ),
                  },
                  {
                    key: 'plan',
                    header: 'Gói',
                    render: (p) => (
                      <span className="inline-flex flex-col items-start gap-0.5">
                        {p.paymentKind === 'STORAGE_ADDON' && <Badge tone="info">Dung lượng</Badge>}
                        {p.description}
                      </span>
                    ),
                  },
                  {
                    key: 'amount',
                    header: 'Số tiền',
                    className: 'text-right',
                    render: (p) => <span className="font-semibold">{money(p.amount)}</span>,
                  },
                  {
                    key: 'ref',
                    header: 'Nội dung CK',
                    render: (p) => <span className="font-mono text-sm font-semibold">{p.transferReference}</span>,
                  },
                  { key: 'period', header: 'Kỳ', render: (p) => `${date(p.coveredPeriodStart)} – ${date(p.coveredPeriodEnd)}` },
                  { key: 'created', header: 'Yêu cầu lúc', render: (p) => dateTime(p.createdAt) },
                  {
                    key: 'method',
                    header: 'Hình thức',
                    render: (p) => (p.status === 'PENDING' ? '—' : (PLAN_PAYMENT_METHOD[p.paymentMethod] ?? p.paymentMethod ?? '—')),
                  },
                  {
                    key: 'status',
                    header: 'Trạng thái',
                    render: (p) =>
                      p.status === 'PENDING' ? (
                        <div className="flex flex-wrap gap-1">
                          <Button
                            variant="solid"
                            size="xs"
                            disabled={confirm.isPending}
                            onClick={() => {
                              const ref = window.prompt(
                                `Xác nhận đã nhận ${money(p.amount)} từ ${p.teacherName}?\nMã giao dịch ngân hàng (không bắt buộc):`,
                                '',
                              )
                              if (ref !== null)
                                confirm.mutate(
                                  { id: p.id, transactionReference: ref || null },
                                  { onSuccess: () => toast.success('Đã kích hoạt gói'), onError: fail },
                                )
                            }}
                          >
                            Xác nhận
                          </Button>
                          <Button
                            variant="danger-ghost"
                            size="xs"
                            onClick={() => {
                              const note = window.prompt('Lý do (giáo viên sẽ thấy):', 'Chưa nhận được thanh toán')
                              if (note !== null) reject.mutate({ id: p.id, note }, { onError: fail })
                            }}
                          >
                            Từ chối
                          </Button>
                        </div>
                      ) : (
                        <span className="flex flex-col items-start">
                          <Badge tone={STATUS[p.status].tone}>{STATUS[p.status].label}</Badge>
                          {p.adminNote && <span className="text-xs text-ink-muted">{p.adminNote}</span>}
                        </span>
                      ),
                  },
                ]}
              />
            )}
          </QueryState>
        </Card>
      </Reveal>
    </>
  )
}
