import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { Copy, KeyRound, RefreshCw, Unplug, Zap } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Field, Input } from '../../../components/ui/Field.jsx'
import { QueryState } from '../../../components/ui/Feedback.jsx'
import { useConnectPayos, useDisconnectPayos, usePayosAccount, useVerifyPayos } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { dateTime, money } from '../../../lib/format.js'

// Connection badge: not connected / keys saved but webhook not confirmed / active
function StatusBadge({ account }) {
  if (!account.connected) return <Badge>Chưa kết nối</Badge>
  if (!account.webhookConfirmed) return <Badge tone="warning">Đã kết nối – chờ xác minh webhook</Badge>
  return <Badge tone="success">Đang hoạt động</Badge>
}

// Form with the 3 keys from my.payos.vn; keys are sent once and never shown again (only the last 4 characters)
function ConnectForm({ onCancel }) {
  const connect = useConnectPayos()
  const { register, handleSubmit, formState } = useForm({ defaultValues: { clientId: '', apiKey: '', checksumKey: '' } })
  const onSubmit = (v) =>
    connect.mutate(v, {
      onSuccess: (r) =>
        r.webhookConfirmed ? toast.success('Đã kết nối PayOS') : toast.warning('Đã lưu khoá, nhưng chưa xác minh được webhook với PayOS'),
      onError: (e) => toast.error(errorMessage(e)),
    })
  return (
    <form onSubmit={handleSubmit(onSubmit)} className="grid grid-cols-1 gap-3" noValidate autoComplete="off">
      <Field label="Client ID" required error={formState.errors.clientId && 'Nhập Client ID'}>
        {(id) => <Input id={id} autoComplete="off" spellCheck={false} {...register('clientId', { required: true })} />}
      </Field>
      <Field label="API Key" required error={formState.errors.apiKey && 'Nhập API Key'}>
        {(id) => <Input id={id} type="password" autoComplete="off" {...register('apiKey', { required: true })} />}
      </Field>
      <Field label="Checksum Key" required error={formState.errors.checksumKey && 'Nhập Checksum Key'}>
        {(id) => <Input id={id} type="password" autoComplete="off" {...register('checksumKey', { required: true })} />}
      </Field>
      <div className="flex flex-col gap-2 sm:flex-row">
        <Button type="submit" variant="solid" size="sm" disabled={connect.isPending}>
          <KeyRound className="size-4" strokeWidth={2} /> {connect.isPending ? 'Đang kết nối…' : 'Kết nối'}
        </Button>
        {onCancel && (
          <Button type="button" variant="ghost" size="sm" onClick={onCancel}>
            Huỷ
          </Button>
        )}
      </div>
    </form>
  )
}

// Saved connection: masked keys, webhook URL, last error, verify / replace / disconnect
function Connected({ account, onReplace }) {
  const verify = useVerifyPayos()
  const disconnect = useDisconnectPayos()
  const keys = [
    ['Client ID', account.clientIdLast4],
    ['API Key', account.apiKeyLast4],
    ['Checksum Key', account.checksumKeyLast4],
  ]
  const onVerify = () =>
    verify.mutate(null, {
      onSuccess: (r) =>
        r.webhookConfirmed ? toast.success('Đã xác minh webhook PayOS') : toast.error(r.lastError ?? 'Chưa xác minh được'),
      onError: (e) => toast.error(errorMessage(e)),
    })
  const onDisconnect = () =>
    window.confirm('Ngắt kết nối PayOS? Các link thanh toán đang mở sẽ không còn tự ghi nhận.') &&
    disconnect.mutate(null, { onSuccess: () => toast.success('Đã ngắt kết nối PayOS'), onError: (e) => toast.error(errorMessage(e)) })
  return (
    <div className="flex flex-col gap-4">
      <dl className="grid grid-cols-1 gap-3 sm:grid-cols-3">
        {keys.map(([label, last4]) => (
          <div key={label} className="rounded-2xl bg-[#f1f5f9] p-4">
            <dt className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">{label}</dt>
            <dd className="mt-1 font-mono font-bold text-ink">••••{last4}</dd>
          </div>
        ))}
      </dl>
      <div>
        <p className="mb-1.5 text-sm font-semibold text-ink">URL webhook của bạn</p>
        <div className="flex flex-col gap-2 sm:flex-row">
          <p className="min-w-0 flex-1 rounded-xl border border-line bg-app px-3 py-2.5 font-mono text-xs break-all text-ink-muted">
            {account.webhookUrl}
          </p>
          <Button
            variant="secondary"
            size="sm"
            onClick={() => navigator.clipboard?.writeText(account.webhookUrl).then(() => toast.success('Đã sao chép URL webhook'))}
          >
            <Copy className="size-4" strokeWidth={2} /> Sao chép
          </Button>
        </div>
        <p className="mt-1.5 text-xs text-ink-muted">
          EduScrib tự đăng ký URL này với PayOS khi kết nối. Kết nối từ {dateTime(account.connectedAt)}
          {account.webhookConfirmedAt ? ` · xác minh lúc ${dateTime(account.webhookConfirmedAt)}` : ''}.
        </p>
      </div>
      {account.lastError && (
        <p className="rounded-2xl bg-danger/10 p-3 text-sm text-danger" role="alert">
          {account.lastError}
        </p>
      )}
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap">
        {!account.webhookConfirmed && (
          <Button variant="solid" size="sm" onClick={onVerify} disabled={verify.isPending}>
            <RefreshCw className={`size-4 ${verify.isPending ? 'animate-spin' : ''}`} strokeWidth={2} /> Xác minh lại
          </Button>
        )}
        <Button variant="secondary" size="sm" onClick={onReplace}>
          <KeyRound className="size-4" strokeWidth={2} /> Nhập khoá mới
        </Button>
        <Button variant="danger-ghost" size="sm" onClick={onDisconnect} disabled={disconnect.isPending}>
          <Unplug className="size-4" strokeWidth={2} /> Ngắt kết nối
        </Button>
      </div>
    </div>
  )
}

// PayOS payments that could not be recorded automatically (invoice already paid/void, amount above what is left)
function Issues({ issues }) {
  if (!issues?.length) return null
  return (
    <div className="border-t border-line pt-4">
      <p className="text-sm font-semibold text-ink">Thanh toán cần kiểm tra</p>
      <p className="text-xs text-ink-muted">Tiền đã vào tài khoản PayOS của bạn nhưng chưa tự ghi nhận — ghi nhận tay hoặc hoàn tiền.</p>
      <ul className="mt-2 divide-y divide-line">
        {issues.map((i) => (
          <li key={i.transactionId} className="flex flex-col gap-0.5 py-2.5 text-sm sm:flex-row sm:items-baseline sm:gap-3">
            <span className="shrink-0 text-ink-muted">{dateTime(i.transactionAt)}</span>
            <span className="shrink-0 font-bold text-ink">{money(i.amount)}</span>
            <span className="min-w-0 text-ink">
              {i.invoiceNumber ? `Phiếu ${i.invoiceNumber}` : 'Phiếu'}
              {i.studentName ? ` · ${i.studentName}` : ''}
              {i.note ? <span className="text-ink-muted"> — {i.note}</span> : null}
            </span>
          </li>
        ))}
      </ul>
    </div>
  )
}

// Settings card: the teacher's own PayOS account for online tuition payments
export default function PayosCard({ title = 'Thanh toán online PayOS' }) {
  const account = usePayosAccount()
  const [replacing, setReplacing] = useState(false)
  return (
    <Card>
      <CardHeader
        icon={Zap}
        title={title}
        subtitle="Học viên thanh toán qua PayOS, phiếu học phí được tự ghi nhận kèm phiếu thu"
        actions={account.data && <StatusBadge account={account.data} />}
      />
      <QueryState query={account}>
        {(a) => (
          <CardBody className="flex flex-col gap-4">
            {!a.connected || replacing ? (
              <>
                <ul className="list-disc space-y-1 pl-5 text-sm text-ink-muted">
                  <li>Tiền vào thẳng tài khoản ngân hàng bạn đã liên kết với PayOS, EduScrib không giữ tiền.</li>
                  <li>Khi học viên thanh toán xong, phiếu tự chuyển "Đã đóng" (hoặc "Đóng một phần") và có phiếu thu.</li>
                  <li>
                    Lấy Client ID, API Key, Checksum Key tại{' '}
                    <a href="https://my.payos.vn" target="_blank" rel="noreferrer" className="font-semibold text-primary underline">
                      my.payos.vn
                    </a>{' '}
                    → Kênh thanh toán.
                  </li>
                </ul>
                <ConnectForm onCancel={a.connected ? () => setReplacing(false) : null} />
              </>
            ) : (
              <Connected account={a} onReplace={() => setReplacing(true)} />
            )}
            <Issues issues={a.issues} />
          </CardBody>
        )}
      </QueryState>
    </Card>
  )
}
