import { useState } from 'react'
import { useForm, useWatch } from 'react-hook-form'
import { toast } from 'sonner'
import { Landmark, RotateCcw, Save } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Field, Input, Select } from '../../../components/ui/Field.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import PasswordConfirmDialog from './PasswordConfirmDialog.jsx'
import { useBillingAccount, useResetBillingAccount, useSaveBillingAccount } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { BANKS, bankName, vietQrPreviewUrl } from '../../../lib/banks.js'
import { dateTime } from '../../../lib/format.js'

// Select value for a bank outside the BIN list (BIN + short name typed by the admin)
const OTHER_BANK = 'OTHER'
const DEFAULT_BIN = BANKS[0][0]

/** Form values pre-filled from the current account (a BIN outside the list opens the "other bank" fields). */
function formDefaults(account) {
  const bin = account.bankBin ?? ''
  const known = bin && bankName(bin) != null
  return {
    bankChoice: !bin ? DEFAULT_BIN : known ? bin : OTHER_BANK,
    customBin: known ? '' : bin,
    customName: known ? '' : (account.bankShortName ?? ''),
    accountNumber: account.accountNumber ?? '',
    accountHolderName: account.accountHolderName ?? '',
  }
}

/** Collapses whitespace and upper-cases the holder name, as the server stores it. */
const normalizeHolder = (value) => value.trim().replace(/\s+/g, ' ').toUpperCase()

/** Request body (without the password) from the form values. */
function toBody(v) {
  const other = v.bankChoice === OTHER_BANK
  return {
    bankBin: other ? v.customBin.trim() : v.bankChoice,
    bankShortName: other ? v.customName.trim() : bankName(v.bankChoice),
    accountNumber: v.accountNumber.trim(),
    accountHolderName: normalizeHolder(v.accountHolderName),
  }
}

// Source chip of the account currently printed on plan payment requests
function SourceChip({ source }) {
  if (source === 'DATABASE') return <Badge tone="primary">Cấu hình trong app</Badge>
  if (source === 'ENVIRONMENT') return <Badge>Biến môi trường</Badge>
  return <Badge>Chưa cấu hình</Badge>
}

// Current account tile (same look as the teacher's VietQR bank tile)
function CurrentAccount({ account }) {
  if (account.source === 'NONE') {
    return (
      <EmptyState
        icon={Landmark}
        title="Chưa có tài khoản nhận tiền"
        description="Giáo viên chỉ thanh toán được qua PayOS (nếu đã bật). Nhập tài khoản bên dưới để in mã VietQR."
      />
    )
  }
  return (
    <div className="flex flex-col rounded-2xl bg-[#f1f5f9] p-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex min-w-0 items-center gap-3">
          <span className="inline-flex size-11 shrink-0 items-center justify-center rounded-xl bg-paper text-xs font-extrabold text-primary">
            {account.bankShortName.slice(0, 3).toUpperCase()}
          </span>
          <p className="min-w-0 font-bold break-words text-ink">{account.bankShortName}</p>
        </div>
        <SourceChip source={account.source} />
      </div>
      <p className="mt-4 text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">Số tài khoản</p>
      <p className="text-2xl font-extrabold tracking-wide break-all text-ink">{account.accountNumber}</p>
      <p className="mt-2 text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">Chủ tài khoản</p>
      <p className="font-bold break-words text-ink">{account.accountHolderName}</p>
      {account.updatedAt && <p className="mt-3 text-xs text-ink-muted">Cập nhật lúc {dateTime(account.updatedAt)}</p>}
    </div>
  )
}

// Card content once the current account is loaded
function BillingAccountBody({ account }) {
  const save = useSaveBillingAccount()
  const reset = useResetBillingAccount()
  const [pendingBody, setPendingBody] = useState(null)
  const [resetting, setResetting] = useState(false)
  const form = useForm({ defaultValues: formDefaults(account) })
  const { register, handleSubmit, setValue, control, formState } = form
  const errors = formState.errors
  const values = useWatch({ control })
  const other = values.bankChoice === OTHER_BANK
  const preview = toBody({
    bankChoice: values.bankChoice ?? DEFAULT_BIN,
    customBin: values.customBin ?? '',
    customName: values.customName ?? '',
    accountNumber: values.accountNumber ?? '',
    accountHolderName: values.accountHolderName ?? '',
  })
  const qrUrl = /^[0-9A-Za-z]{4,30}$/.test(preview.accountNumber) ? vietQrPreviewUrl({ ...preview, addInfo: 'ES XEMTRUOC' }) : null
  const pending = account.pendingTransferRequests

  const onSave = (currentPassword) =>
    save.mutate(
      { ...pendingBody, currentPassword },
      {
        onSuccess: (saved) => {
          toast.success('Đã lưu tài khoản nhận tiền')
          setPendingBody(null)
          form.reset(formDefaults(saved))
        },
        onError: (e) => toast.error(errorMessage(e)),
      },
    )
  const onReset = (currentPassword) =>
    reset.mutate(currentPassword, {
      onSuccess: (after) => {
        toast.success('Đã chuyển về cấu hình môi trường')
        setResetting(false)
        form.reset(formDefaults(after))
      },
      onError: (e) => toast.error(errorMessage(e)),
    })

  return (
    <>
      <CardBody>
        <CurrentAccount account={account} />
      </CardBody>
      <CardBody className="border-t border-line">
        <form onSubmit={handleSubmit((v) => setPendingBody(toBody(v)))} className="grid grid-cols-1 gap-3 md:grid-cols-2" noValidate>
          <Field label="Ngân hàng" required className="md:col-span-2">
            {(id) => (
              <Select id={id} {...register('bankChoice')}>
                {BANKS.map(([bin, name]) => (
                  <option key={bin} value={bin}>
                    {name}
                  </option>
                ))}
                <option value={OTHER_BANK}>Ngân hàng khác…</option>
              </Select>
            )}
          </Field>
          {other && (
            <>
              <Field label="Mã BIN ngân hàng" required hint="6 chữ số theo danh sách NAPAS" error={errors.customBin?.message}>
                {(id) => (
                  <Input
                    id={id}
                    inputMode="numeric"
                    maxLength={6}
                    {...register('customBin', {
                      validate: (v) => !other || /^\d{6}$/.test(v.trim()) || 'Mã BIN ngân hàng gồm 6 chữ số',
                    })}
                  />
                )}
              </Field>
              <Field label="Tên viết tắt" required error={errors.customName?.message}>
                {(id) => (
                  <Input
                    id={id}
                    maxLength={50}
                    {...register('customName', { validate: (v) => !other || v.trim().length > 0 || 'Nhập tên ngân hàng' })}
                  />
                )}
              </Field>
            </>
          )}
          <Field label="Số tài khoản" required error={errors.accountNumber?.message}>
            {(id) => (
              <Input
                id={id}
                autoCapitalize="characters"
                maxLength={30}
                {...register('accountNumber', {
                  validate: (v) => /^[0-9A-Za-z]{4,30}$/.test(v.trim()) || 'Số tài khoản chỉ gồm chữ và số (4–30 ký tự)',
                })}
              />
            )}
          </Field>
          <Field label="Tên chủ tài khoản" required error={errors.accountHolderName?.message}>
            {(id) => (
              <Input
                id={id}
                placeholder="CONG TY EDUSCRIB"
                maxLength={100}
                {...register('accountHolderName', {
                  validate: (v) => v.trim().length > 0 || 'Nhập tên chủ tài khoản',
                  onBlur: (e) => setValue('accountHolderName', normalizeHolder(e.target.value)),
                })}
              />
            )}
          </Field>
          <div className="flex flex-col items-start gap-2 border-t border-line pt-4 md:col-span-2">
            <p className="text-sm font-semibold text-ink">Xem trước mã QR</p>
            {qrUrl ? (
              <img src={qrUrl} alt="Mã VietQR xem trước" loading="lazy" className="h-auto w-48 max-w-full" />
            ) : (
              <p className="text-sm text-ink-muted">Nhập mã BIN và số tài khoản hợp lệ để xem trước.</p>
            )}
            <p className="text-xs text-ink-muted">Mã QR mẫu, không kèm số tiền.</p>
          </div>
          <div className="flex flex-col gap-2 md:col-span-2 md:flex-row">
            <Button type="submit" variant="solid" size="sm" className="w-full md:w-auto">
              <Save className="size-4" strokeWidth={2} /> Lưu tài khoản
            </Button>
            {account.source === 'DATABASE' && (
              <Button type="button" variant="danger-ghost" size="sm" className="w-full md:w-auto" onClick={() => setResetting(true)}>
                <RotateCcw className="size-4" strokeWidth={2} /> Dùng cấu hình môi trường
              </Button>
            )}
          </div>
        </form>
      </CardBody>
      <PasswordConfirmDialog
        open={pendingBody != null}
        onClose={() => setPendingBody(null)}
        onConfirm={onSave}
        title="Lưu tài khoản nhận tiền?"
        confirmLabel="Lưu tài khoản"
        pending={save.isPending}
        description={
          pendingBody && (
            <div className="flex flex-col gap-2">
              <p>
                Giáo viên sẽ chuyển tiền mua gói vào {pendingBody.bankShortName} · {pendingBody.accountNumber} ·{' '}
                {pendingBody.accountHolderName}.
              </p>
              {pending > 0 && (
                <p>
                  {pending} yêu cầu chuyển khoản đang chờ sẽ hiện mã QR của tài khoản mới; khoản đã chuyển vào tài khoản cũ vẫn xác nhận
                  tay ở Thanh toán gói.
                </p>
              )}
            </div>
          )
        }
      />
      <PasswordConfirmDialog
        open={resetting}
        onClose={() => setResetting(false)}
        onConfirm={onReset}
        title="Dùng cấu hình môi trường?"
        confirmLabel="Xoá cấu hình trong app"
        tone="danger"
        pending={reset.isPending}
        description={
          account.environmentConfigured
            ? 'Tài khoản nhập trong app sẽ bị xoá và hệ thống quay về tài khoản trong biến môi trường.'
            : 'Tài khoản nhập trong app sẽ bị xoá. Biến môi trường chưa có tài khoản nên giáo viên sẽ không thấy thông tin chuyển khoản.'
        }
      />
    </>
  )
}

// Admin settings card: bank account teachers transfer plan payments to (VietQR on plan payment requests)
export default function BillingAccountCard() {
  const account = useBillingAccount()
  return (
    <Card>
      <CardHeader icon={Landmark} title="Tài khoản nhận tiền mua gói" subtitle="In mã VietQR trên yêu cầu thanh toán gói của giáo viên" />
      <QueryState query={account}>{(a) => <BillingAccountBody account={a} />}</QueryState>
    </Card>
  )
}
