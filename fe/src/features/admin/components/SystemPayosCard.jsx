import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { AlertTriangle, Copy, KeyRound, RefreshCw, Unplug, Zap } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Field, Input } from '../../../components/ui/Field.jsx'
import { QueryState } from '../../../components/ui/Feedback.jsx'
import PasswordConfirmDialog from './PasswordConfirmDialog.jsx'
import { useConfirmSystemPayosWebhook, useConnectSystemPayos, useDisconnectSystemPayos, useSystemPayos } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { dateTime } from '../../../lib/format.js'

const EMPTY_KEYS = { clientId: '', apiKey: '', checksumKey: '' }
// Server message when PayOS rejected the new keys (the password was right, so the dialog closes and the form stays)
const VERIFY_FAILED = 'Không xác minh được với PayOS'

// Source badge + chip: not configured / keys entered in the app / environment variables
function SourceBadges({ status }) {
  if (status.source === 'DATABASE') {
    return (
      <>
        <Badge tone="success">Đang hoạt động</Badge>
        <Badge tone="primary">Cấu hình trong app</Badge>
      </>
    )
  }
  if (status.source === 'ENVIRONMENT') {
    return (
      <>
        <Badge tone="info">Đang hoạt động</Badge>
        <Badge>Biến môi trường</Badge>
      </>
    )
  }
  return <Badge>Chưa cấu hình</Badge>
}

// One row of the info list (thin dividers, no nested boxes)
function InfoRow({ label, children }) {
  return (
    <div className="flex flex-col gap-0.5 py-3 sm:flex-row sm:items-baseline sm:gap-4">
      <dt className="shrink-0 text-sm text-ink-muted sm:w-48">{label}</dt>
      <dd className="min-w-0 text-sm font-semibold text-ink">{children}</dd>
    </div>
  )
}

// The 3 keys from my.payos.vn; submitting opens the password dialog (keys are verified with PayOS before saving)
function KeysForm({ form, onSubmit, onCancel }) {
  const { register, handleSubmit, formState } = form
  return (
    <form onSubmit={handleSubmit(onSubmit)} className="grid grid-cols-1 gap-3 border-t border-line pt-4" noValidate autoComplete="off">
      <p className="text-sm text-ink-muted">
        Lấy Client ID, API Key, Checksum Key tại{' '}
        <a href="https://my.payos.vn" target="_blank" rel="noreferrer" className="font-semibold text-primary underline">
          my.payos.vn
        </a>{' '}
        → Kênh thanh toán. Khoá được mã hoá khi lưu và không bao giờ hiển thị lại.
      </p>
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
        <Button type="submit" variant="solid" size="sm" className="w-full sm:w-auto">
          <KeyRound className="size-4" strokeWidth={2} /> Xác minh & lưu
        </Button>
        <Button type="button" variant="ghost" size="sm" className="w-full sm:w-auto" onClick={onCancel}>
          Huỷ
        </Button>
      </div>
    </form>
  )
}

// Card content once the status is loaded
function SystemPayosBody({ status }) {
  const connect = useConnectSystemPayos()
  const disconnect = useDisconnectSystemPayos()
  const confirmWebhook = useConfirmSystemPayosWebhook()
  const form = useForm({ defaultValues: EMPTY_KEYS })
  const [editing, setEditing] = useState(false)
  const [pendingKeys, setPendingKeys] = useState(null)
  const [disconnecting, setDisconnecting] = useState(false)

  const onVerifyWebhook = () =>
    confirmWebhook.mutate(null, {
      onSuccess: (r) => (r.confirmed ? toast.success : toast.error)(r.message, { description: r.webhookUrl }),
      onError: (e) => toast.error(errorMessage(e)),
    })
  const onConnect = (currentPassword) =>
    connect.mutate(
      { ...pendingKeys, currentPassword },
      {
        onSuccess: () => {
          toast.success('Đã kết nối PayOS hệ thống')
          setPendingKeys(null)
          setEditing(false)
          form.reset(EMPTY_KEYS)
        },
        onError: (e) => {
          const message = errorMessage(e)
          toast.error(message)
          // Wrong keys: close the dialog and keep the form; wrong password/lockout: keep the dialog open
          if (message.startsWith(VERIFY_FAILED)) setPendingKeys(null)
        },
      },
    )
  const onDisconnect = (currentPassword) =>
    disconnect.mutate(currentPassword, {
      onSuccess: () => {
        toast.success('Đã ngắt kết nối PayOS hệ thống')
        setDisconnecting(false)
      },
      onError: (e) => toast.error(errorMessage(e)),
    })

  const open = status.openCheckouts
  const masked = (last4) => (last4 ? `••••${last4}` : '—')
  const fallback = status.environmentConfigured
    ? `Sau khi ngắt, hệ thống dùng khoá trong biến môi trường (••••${status.environmentClientIdLast4}).`
    : 'Sau khi ngắt, thanh toán gói chỉ còn chuyển khoản VietQR.'

  return (
    <CardBody className="flex flex-col gap-4">
      {status.storedKeysUnreadable && (
        <p className="flex items-start gap-2 rounded-2xl bg-accent-soft p-3 text-sm text-accent-strong" role="alert">
          <AlertTriangle className="mt-0.5 size-4 shrink-0" strokeWidth={2} aria-hidden="true" />
          Khoá đã lưu không giải mã được (đổi JWT_SECRET) — nhập lại khoá.
        </p>
      )}
      {status.configured ? (
        <dl className="divide-y divide-line">
          <InfoRow label="Client ID">
            <span className="font-mono">{masked(status.clientIdLast4)}</span>
          </InfoRow>
          <InfoRow label="API Key">
            <span className="font-mono">{masked(status.apiKeyLast4)}</span>
          </InfoRow>
          <InfoRow label="Checksum Key">
            <span className="font-mono">{masked(status.checksumKeyLast4)}</span>
          </InfoRow>
          {status.connectedAt && <InfoRow label="Kết nối lúc">{dateTime(status.connectedAt)}</InfoRow>}
          {status.source === 'DATABASE' && (
            <InfoRow label="Xác minh webhook gần nhất">{status.webhookConfirmedAt ? dateTime(status.webhookConfirmedAt) : '—'}</InfoRow>
          )}
          <InfoRow label="Link thanh toán gói đang mở">{open}</InfoRow>
        </dl>
      ) : (
        <p className="text-sm text-ink-muted">
          Chưa có khoá PayOS hệ thống — giáo viên thanh toán gói bằng chuyển khoản VietQR và bạn xác nhận tay ở Thanh toán gói.
        </p>
      )}
      <div>
        <p className="mb-1.5 text-sm font-semibold text-ink">URL webhook hệ thống</p>
        <div className="flex flex-col gap-2 sm:flex-row">
          <p className="min-w-0 flex-1 rounded-xl border border-line bg-app px-3 py-2.5 font-mono text-xs break-all text-ink-muted">
            {status.webhookUrl}
          </p>
          <Button
            variant="secondary"
            size="sm"
            onClick={() => navigator.clipboard?.writeText(status.webhookUrl).then(() => toast.success('Đã sao chép URL webhook'))}
          >
            <Copy className="size-4" strokeWidth={2} /> Sao chép
          </Button>
        </div>
        <p className="mt-1.5 text-xs text-ink-muted">EduScrib tự đăng ký URL này với PayOS khi kết nối (cần địa chỉ public).</p>
      </div>
      {status.lastError && !status.storedKeysUnreadable && (
        <p className="text-sm text-danger" role="alert">
          Lỗi gần nhất: {status.lastError}
        </p>
      )}
      {editing ? (
        <KeysForm form={form} onSubmit={(v) => setPendingKeys(v)} onCancel={() => (setEditing(false), form.reset(EMPTY_KEYS))} />
      ) : (
        <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap">
          {status.configured && (
            <Button variant="secondary" size="sm" onClick={onVerifyWebhook} disabled={confirmWebhook.isPending}>
              <RefreshCw className={`size-4 ${confirmWebhook.isPending ? 'animate-spin' : ''}`} strokeWidth={2} /> Xác minh lại webhook
            </Button>
          )}
          <Button variant={status.configured ? 'secondary' : 'solid'} size="sm" onClick={() => setEditing(true)}>
            <KeyRound className="size-4" strokeWidth={2} /> {status.configured ? 'Nhập khoá mới' : 'Kết nối PayOS'}
          </Button>
          {status.source === 'DATABASE' && (
            <Button variant="danger-ghost" size="sm" onClick={() => setDisconnecting(true)}>
              <Unplug className="size-4" strokeWidth={2} /> Ngắt kết nối
            </Button>
          )}
        </div>
      )}
      <PasswordConfirmDialog
        open={pendingKeys != null}
        onClose={() => setPendingKeys(null)}
        onConfirm={onConnect}
        title="Xác nhận kết nối PayOS"
        confirmLabel="Kết nối"
        pending={connect.isPending}
        description={
          <div className="flex flex-col gap-2">
            <p>Hệ thống sẽ xác minh khoá với PayOS trước khi lưu.</p>
            {open > 0 && (
              <p>
                Nếu Client ID khác tài khoản hiện tại, {open} link thanh toán gói đang mở sẽ bị huỷ; giáo viên tạo lại link mới, tiền đã
                trả vào link cũ vẫn được ghi nhận.
              </p>
            )}
          </div>
        }
      />
      <PasswordConfirmDialog
        open={disconnecting}
        onClose={() => setDisconnecting(false)}
        onConfirm={onDisconnect}
        title="Ngắt kết nối PayOS hệ thống?"
        confirmLabel="Ngắt kết nối"
        tone="danger"
        pending={disconnect.isPending}
        description={
          <div className="flex flex-col gap-2">
            {open > 0 && <p>{open} link đang mở sẽ bị huỷ.</p>}
            <p>{fallback}</p>
          </div>
        }
      />
    </CardBody>
  )
}

// Admin settings card: EduScrib's own PayOS account for automatic plan and storage payments
export default function SystemPayosCard() {
  const status = useSystemPayos()
  return (
    <Card>
      <CardHeader
        icon={Zap}
        title="PayOS hệ thống"
        subtitle="Thanh toán gói & dung lượng tự kích hoạt"
        actions={status.data && <SourceBadges status={status.data} />}
      />
      <QueryState query={status}>{(s) => <SystemPayosBody status={s} />}</QueryState>
    </Card>
  )
}
