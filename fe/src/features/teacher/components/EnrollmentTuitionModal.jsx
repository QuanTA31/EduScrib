import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { Minus, Package, Plus, Trash2, TrendingDown, TrendingUp } from 'lucide-react'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../../components/ui/Badge.jsx'
import Tabs from '../../../components/ui/Tabs.jsx'
import Segmented from '../../../components/ui/Segmented.jsx'
import { Field, Input, Select } from '../../../components/ui/Field.jsx'
import { ErrorState, SkeletonRows } from '../../../components/ui/Feedback.jsx'
import {
  useAddAdjustment,
  useAddDiscount,
  useAddSurcharge,
  useCreatePackageInvoice,
  useEnrollmentTuition,
  useRemoveAdjustment,
  useRemoveDiscount,
  useRemoveSurcharge,
  useSetTuitionOverride,
} from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { DISCOUNT_TYPE, PACKAGE_STATUS, SURCHARGE_TYPE } from '../../../lib/labels.js'
import { date, FEE_MODEL_LABELS, feeLabel, isoDate, money } from '../../../lib/format.js'

const handle = (promise, message, after) =>
  promise.then((result) => (toast.success(message), after?.(result))).catch((e) => toast.error(errorMessage(e)))

const numberOrNull = (value) => (value === '' || value == null ? null : Number(value))
const TRI_STATE = [
  { value: '', label: 'Theo lớp' },
  { value: 'true', label: 'Có tính' },
  { value: 'false', label: 'Không tính' },
]
const triToBool = (value) => (value === '' ? null : value === 'true')
const boolToTri = (value) => (value == null ? '' : String(value))

/** Custom fee for this student (higher or lower than the class) and absence rule. */
function FeeSection({ t }) {
  const save = useSetTuitionOverride(t.enrollmentId)
  const { register, handleSubmit, reset } = useForm({
    defaultValues: {
      customFeeAmount: t.customFeeAmount ?? '',
      chargesUnexcusedAbsence: boolToTri(t.overrideChargesUnexcusedAbsence),
      chargesExcusedAbsence: boolToTri(t.overrideChargesExcusedAbsence),
      note: t.overrideNote ?? '',
    },
  })
  const unit = {
    MONTHLY: 'mỗi tháng',
    PER_SESSION: 'mỗi buổi',
    PREPAID_PACKAGE: `mỗi gói ${t.packageSessionCount} buổi`,
  }[t.feeModel]
  const submit = (v) =>
    handle(
      save.mutateAsync({
        customFeeAmount: numberOrNull(v.customFeeAmount),
        chargesUnexcusedAbsence: triToBool(v.chargesUnexcusedAbsence),
        chargesExcusedAbsence: triToBool(v.chargesExcusedAbsence),
        note: v.note || null,
      }),
      'Đã lưu học phí riêng',
    )

  return (
    <form className="flex flex-col gap-4" onSubmit={handleSubmit(submit)}>
      <p className="text-sm text-ink-muted">
        Đặt mức học phí riêng cho học viên này (cao hơn hoặc thấp hơn mức của lớp). Áp dụng cho các phiếu lập sau khi lưu; phiếu đã lập giữ
        nguyên.
      </p>
      <Field label={`Học phí riêng (${unit})`} hint={`Để trống = theo lớp (${money(t.classFeeAmount)})`}>
        {(id) => (
          <Input
            id={id}
            type="number"
            min="0"
            step="1000"
            inputMode="numeric"
            placeholder={String(t.classFeeAmount ?? '')}
            {...register('customFeeAmount')}
          />
        )}
      </Field>
      {t.feeModel !== 'MONTHLY' && (
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <Field label="Vắng không phép" hint={`Lớp: ${t.classChargesUnexcusedAbsence ? 'có tính' : 'không tính'}`}>
            {(id) => (
              <Select id={id} {...register('chargesUnexcusedAbsence')}>
                {TRI_STATE.map((o) => (
                  <option key={o.value} value={o.value}>
                    {o.label}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          <Field label="Vắng có phép" hint={`Lớp: ${t.classChargesExcusedAbsence ? 'có tính' : 'không tính'}`}>
            {(id) => (
              <Select id={id} {...register('chargesExcusedAbsence')}>
                {TRI_STATE.map((o) => (
                  <option key={o.value} value={o.value}>
                    {o.label}
                  </option>
                ))}
              </Select>
            )}
          </Field>
        </div>
      )}
      <Field label="Ghi chú">{(id) => <Input id={id} placeholder="VD: giữ học phí cũ từ năm trước" {...register('note')} />}</Field>
      <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
        <Button
          variant="secondary"
          size="sm"
          disabled={save.isPending}
          onClick={() =>
            handle(save.mutateAsync({}), 'Đã về mức học phí của lớp', () =>
              reset({
                customFeeAmount: '',
                chargesUnexcusedAbsence: '',
                chargesExcusedAbsence: '',
                note: '',
              }),
            )
          }
        >
          Dùng mức của lớp
        </Button>
        <Button type="submit" variant="solid" size="sm" disabled={save.isPending}>
          Lưu học phí riêng
        </Button>
      </div>
    </form>
  )
}

const valueText = (type, value) => (type === 'PERCENTAGE' ? `${value}%` : type === 'FREE_SESSIONS' ? `${value} buổi` : money(value))

/** Fee increases (surcharges) and decreases (discounts) over a date range. */
function PriceChangeSection({ t }) {
  const [direction, setDirection] = useState('decrease')
  const addDiscount = useAddDiscount(t.enrollmentId)
  const addSurcharge = useAddSurcharge(t.enrollmentId)
  const removeDiscount = useRemoveDiscount()
  const removeSurcharge = useRemoveSurcharge()
  const { register, handleSubmit, reset, formState } = useForm({
    defaultValues: {
      type: 'PERCENTAGE',
      value: 10,
      reason: '',
      validFrom: isoDate(new Date()),
      validUntil: '',
    },
  })
  // Free sessions only make sense when the class bills per session
  const types =
    direction === 'increase'
      ? SURCHARGE_TYPE
      : t.feeModel === 'PER_SESSION'
        ? DISCOUNT_TYPE
        : Object.fromEntries(Object.entries(DISCOUNT_TYPE).filter(([value]) => value !== 'FREE_SESSIONS'))
  const pending = addDiscount.isPending || addSurcharge.isPending

  const items = [
    ...t.surcharges.map((s) => ({
      key: `s${s.id}`,
      up: true,
      label: SURCHARGE_TYPE[s.surchargeType],
      value: valueText(s.surchargeType, s.surchargeValue),
      ...s,
      remove: () => removeSurcharge.mutateAsync(s.id),
    })),
    ...t.discounts.map((d) => ({
      key: `d${d.id}`,
      up: false,
      label: DISCOUNT_TYPE[d.discountType],
      value: valueText(d.discountType, d.discountValue),
      ...d,
      remove: () => removeDiscount.mutateAsync(d.id),
    })),
  ]

  const submit = (v) => {
    const body = {
      reason: v.reason || null,
      validFrom: v.validFrom,
      validUntil: v.validUntil || null,
    }
    const request =
      direction === 'increase'
        ? addSurcharge.mutateAsync({
            ...body,
            surchargeType: v.type,
            surchargeValue: Number(v.value),
          })
        : addDiscount.mutateAsync({
            ...body,
            discountType: v.type,
            discountValue: Number(v.value),
          })
    handle(request, direction === 'increase' ? 'Đã thêm khoản tăng học phí' : 'Đã thêm khoản giảm học phí', () =>
      reset({
        type: 'PERCENTAGE',
        value: 10,
        reason: '',
        validFrom: isoDate(new Date()),
        validUntil: '',
      }),
    )
  }

  return (
    <div className="flex flex-col gap-4">
      <p className="text-sm text-ink-muted">
        Tăng hoặc giảm học phí của riêng học viên này trong một khoảng thời gian. Khi lập phiếu, hệ thống thêm dòng tăng/giảm vào phiếu của
        kỳ có ngày áp dụng.
      </p>
      {items.length === 0 ? (
        <p className="rounded-md border border-dashed border-line px-3 py-4 text-center text-sm text-ink-muted">
          Chưa có khoản tăng/giảm nào.
        </p>
      ) : (
        <ul className="flex flex-col gap-2">
          {items.map((item) => (
            <li key={item.key} className="flex items-start justify-between gap-3 rounded-md border border-line px-3 py-2.5 text-sm">
              <div className="flex min-w-0 items-start gap-3">
                <span
                  className={`mt-0.5 inline-flex size-8 shrink-0 items-center justify-center rounded-full ${item.up ? 'bg-warning/15 text-accent-strong' : 'bg-success/12 text-success'}`}
                >
                  {item.up ? <TrendingUp className="size-4" strokeWidth={1.75} /> : <TrendingDown className="size-4" strokeWidth={1.75} />}
                </span>
                <div className="min-w-0">
                  <p className="font-medium">
                    {item.up ? '+' : '−'} {item.value} <span className="font-normal text-ink-muted">· {item.label}</span>
                  </p>
                  {!item.up && item.discountType === 'FREE_SESSIONS' && t.feeModel !== 'PER_SESSION' && (
                    <p className="text-xs text-ink-muted">(không áp dụng cho lớp theo tháng/gói)</p>
                  )}
                  <p className="text-xs text-ink-muted">
                    {item.reason ? `${item.reason} · ` : ''}từ {date(item.validFrom)}
                    {item.validUntil ? ` đến ${date(item.validUntil)}` : ' (không thời hạn)'}
                  </p>
                </div>
              </div>
              <Button variant="danger-ghost" size="icon" aria-label="Xoá khoản này" onClick={() => handle(item.remove(), 'Đã xoá')}>
                <Trash2 className="size-4" strokeWidth={1.5} />
              </Button>
            </li>
          ))}
        </ul>
      )}
      <form className="flex flex-col gap-3 rounded-md bg-app/70 p-3 sm:p-4" onSubmit={handleSubmit(submit)}>
        <Segmented
          label="Tăng hay giảm"
          value={direction}
          onChange={(value) => {
            setDirection(value)
            reset((v) => ({ ...v, type: 'PERCENTAGE' }))
          }}
          options={[
            { value: 'decrease', label: 'Giảm học phí', icon: TrendingDown },
            { value: 'increase', label: 'Tăng học phí', icon: TrendingUp },
          ]}
        />
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <Field label="Cách tính">
            {(id) => (
              <Select id={id} {...register('type')}>
                {Object.entries(types).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          <Field label="Giá trị" error={formState.errors.value && 'Nhập giá trị lớn hơn 0'}>
            {(id) => <Input id={id} type="number" min="1" inputMode="numeric" {...register('value', { required: true, min: 1 })} />}
          </Field>
          <Field label="Từ ngày">{(id) => <Input id={id} type="date" {...register('validFrom', { required: true })} />}</Field>
          <Field label="Đến ngày" hint="Để trống = không thời hạn">
            {(id) => <Input id={id} type="date" {...register('validUntil')} />}
          </Field>
        </div>
        <Field label="Lý do">
          {(id) => (
            <Input
              id={id}
              placeholder={direction === 'increase' ? 'VD: kèm riêng thêm, phí tài liệu' : 'VD: anh chị em cùng học'}
              {...register('reason')}
            />
          )}
        </Field>
        <Button type="submit" variant="solid" size="sm" className="sm:self-end" disabled={pending}>
          {direction === 'increase' ? 'Thêm khoản tăng' : 'Thêm khoản giảm'}
        </Button>
      </form>
    </div>
  )
}

const SESSION_HELP = {
  PER_SESSION: 'Buổi thêm/bớt được cộng/trừ vào phiếu của kỳ tiếp theo, mặc định theo học phí mỗi buổi của học viên.',
  MONTHLY: 'Lớp học phí theo tháng: nhập đơn giá mỗi buổi thêm/bớt; số tiền được cộng/trừ vào phiếu tháng tiếp theo.',
  PREPAID_PACKAGE: 'Lớp theo gói: thêm/bớt buổi làm thay đổi số buổi còn lại của gói, không tính tiền.',
}

/** Manual +/- sessions (ledger); billed once, or applied to the prepaid balance. */
function SessionsSection({ t }) {
  const [direction, setDirection] = useState('add')
  const add = useAddAdjustment(t.enrollmentId)
  const remove = useRemoveAdjustment()
  const prepaid = t.feeModel === 'PREPAID_PACKAGE'
  const { register, handleSubmit, reset, formState } = useForm({
    defaultValues: {
      count: 1,
      unitAmount: '',
      reason: '',
      effectiveDate: isoDate(new Date()),
    },
  })

  const submit = (v) =>
    handle(
      add.mutateAsync({
        adjustmentCount: (direction === 'add' ? 1 : -1) * Number(v.count),
        unitAmount: prepaid ? null : numberOrNull(v.unitAmount),
        reason: v.reason,
        effectiveDate: v.effectiveDate,
      }),
      direction === 'add' ? 'Đã thêm buổi' : 'Đã bớt buổi',
      () =>
        reset({
          count: 1,
          unitAmount: '',
          reason: '',
          effectiveDate: isoDate(new Date()),
        }),
    )

  return (
    <div className="flex flex-col gap-4">
      <p className="text-sm text-ink-muted">{SESSION_HELP[t.feeModel]}</p>
      {t.adjustments.length === 0 ? (
        <p className="rounded-md border border-dashed border-line px-3 py-4 text-center text-sm text-ink-muted">Chưa thêm/bớt buổi nào.</p>
      ) : (
        <ul className="flex flex-col gap-2">
          {t.adjustments.map((a) => {
            const unit = a.unitAmount ?? (t.feeModel === 'PER_SESSION' ? t.effectiveFeeAmount : null)
            return (
              <li key={a.id} className="flex items-start justify-between gap-3 rounded-md border border-line px-3 py-2.5 text-sm">
                <div className="min-w-0">
                  <p className="font-medium">
                    {a.adjustmentCount > 0 ? `Thêm ${a.adjustmentCount}` : `Bớt ${-a.adjustmentCount}`} buổi · {date(a.effectiveDate)}
                    {!prepaid && unit != null && (
                      <span className="font-normal text-ink-muted">
                        {' '}
                        · {a.adjustmentCount > 0 ? '+' : '−'}
                        {money(Math.abs(a.adjustmentCount) * unit)}
                      </span>
                    )}
                  </p>
                  <p className="text-xs text-ink-muted">{a.reason}</p>
                  {a.appliedToInvoiceId && (
                    <Badge tone="success" className="mt-1">
                      Đã tính vào phiếu
                    </Badge>
                  )}
                </div>
                {!a.appliedToInvoiceId && (
                  <Button
                    variant="danger-ghost"
                    size="icon"
                    aria-label="Xoá điều chỉnh"
                    onClick={() => handle(remove.mutateAsync(a.id), 'Đã xoá điều chỉnh')}
                  >
                    <Trash2 className="size-4" strokeWidth={1.5} />
                  </Button>
                )}
              </li>
            )
          })}
        </ul>
      )}
      <form className="flex flex-col gap-3 rounded-md bg-app/70 p-3 sm:p-4" onSubmit={handleSubmit(submit)}>
        <Segmented
          label="Thêm hay bớt buổi"
          value={direction}
          onChange={setDirection}
          options={[
            { value: 'add', label: 'Thêm buổi', icon: Plus },
            { value: 'remove', label: 'Bớt buổi', icon: Minus },
          ]}
        />
        <div className={`grid grid-cols-1 gap-3 ${prepaid ? 'sm:grid-cols-2' : 'sm:grid-cols-3'}`}>
          <Field label="Số buổi" error={formState.errors.count && 'Từ 1 đến 50 buổi'}>
            {(id) => (
              <Input
                id={id}
                type="number"
                min="1"
                max="50"
                inputMode="numeric"
                {...register('count', { required: true, min: 1, max: 50 })}
              />
            )}
          </Field>
          {!prepaid && (
            <Field
              label="Đơn giá mỗi buổi"
              required={t.feeModel === 'MONTHLY'}
              hint={t.feeModel === 'PER_SESSION' ? `Trống = ${money(t.effectiveFeeAmount)}` : undefined}
              error={formState.errors.unitAmount && 'Nhập đơn giá mỗi buổi'}
            >
              {(id) => (
                <Input
                  id={id}
                  type="number"
                  min="0"
                  step="1000"
                  inputMode="numeric"
                  {...register('unitAmount', {
                    required: t.feeModel === 'MONTHLY',
                  })}
                />
              )}
            </Field>
          )}
          <Field label="Ngày">{(id) => <Input id={id} type="date" {...register('effectiveDate', { required: true })} />}</Field>
        </div>
        <Field label="Lý do" required error={formState.errors.reason && 'Vui lòng nhập lý do'}>
          {(id) => (
            <Input
              id={id}
              placeholder={direction === 'add' ? 'VD: dạy thêm buổi ôn thi' : 'VD: học chung buổi của lớp khác'}
              {...register('reason', { required: true })}
            />
          )}
        </Field>
        <Button type="submit" variant="solid" size="sm" className="sm:self-end" disabled={add.isPending}>
          {direction === 'add' ? 'Thêm buổi' : 'Bớt buổi'}
        </Button>
      </form>
    </div>
  )
}

/** Prepaid balance: packages bought, sessions used, manual changes, what is left. */
function PackageSection({ t }) {
  const create = useCreatePackageInvoice()
  const p = t.prepaid
  const remainingTone = p.remainingSessions <= 0 ? 'text-danger' : p.remainingSessions <= 2 ? 'text-accent-strong' : 'text-success'
  return (
    <div className="flex flex-col gap-4">
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
        {[
          ['Đã mua', p.purchasedSessions, 'text-ink'],
          ['Đã học', p.usedSessions, 'text-ink'],
          ['Thêm / bớt', p.adjustedSessions > 0 ? `+${p.adjustedSessions}` : p.adjustedSessions, 'text-ink'],
          [p.remainingSessions < 0 ? 'Nợ' : 'Còn lại', Math.abs(p.remainingSessions), remainingTone],
        ].map(([label, value, tone]) => (
          <div key={label} className="rounded-md border border-line px-3 py-2.5">
            <p className="text-xs font-semibold uppercase tracking-wide text-ink-muted">{label}</p>
            <p className={`mt-1 text-xl font-bold ${tone}`}>
              {value} <span className="text-sm font-normal text-ink-muted">buổi</span>
            </p>
          </div>
        ))}
      </div>
      {p.remainingSessions <= 0 && (
        <p className="rounded-md bg-danger/8 px-3 py-2 text-sm text-danger">
          Học viên đã dùng hết gói. Lập phiếu gói mới để tiếp tục trừ buổi.
        </p>
      )}
      <ul className="flex flex-col gap-2">
        {p.packages.map((pack, i) => (
          <li key={pack.id} className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-line px-3 py-2.5 text-sm">
            <span className="font-medium">
              Gói {i + 1}: {pack.usedSessions}/{pack.totalSessions} buổi
              <span className="font-normal text-ink-muted"> · mua {date(pack.purchasedOn)}</span>
            </span>
            <StatusBadge status={PACKAGE_STATUS[pack.status]} />
          </li>
        ))}
        {p.packages.length === 0 && <li className="text-sm text-ink-muted">Chưa có gói nào (gói được tạo khi phát hành phiếu gói).</li>}
      </ul>
      <Button
        variant="solid"
        size="sm"
        className="sm:self-end"
        disabled={create.isPending}
        onClick={() => handle(create.mutateAsync(t.enrollmentId), 'Đã lập phiếu gói nháp — mở trang Học phí để phát hành')}
      >
        <Package className="size-4" strokeWidth={1.5} /> Lập phiếu gói mới
      </Button>
    </div>
  )
}

function TuitionPanel({ enrollmentId }) {
  const query = useEnrollmentTuition(enrollmentId)
  const [tab, setTab] = useState('fee')
  if (query.isPending) return <SkeletonRows />
  if (query.isError) return <ErrorState error={query.error} onRetry={query.refetch} />
  const t = query.data
  if (!t.feeModel) return <p className="text-sm text-ink-muted">Lớp chưa thiết lập học phí.</p>
  const prepaid = t.feeModel === 'PREPAID_PACKAGE'
  const tabs = [
    { value: 'fee', label: 'Mức học phí' },
    {
      value: 'price',
      label: 'Tăng / giảm',
      count: t.surcharges.length + t.discounts.length || null,
    },
    {
      value: 'sessions',
      label: 'Thêm / bớt buổi',
      count: t.adjustments.filter((a) => !a.appliedToInvoiceId).length || null,
    },
    ...(prepaid ? [{ value: 'package', label: 'Gói buổi' }] : []),
  ]
  const custom = t.customFeeAmount != null

  return (
    <div className="flex flex-col gap-5">
      <dl className="grid grid-cols-2 gap-3 rounded-md bg-app/70 p-3 text-sm sm:grid-cols-4">
        <div>
          <dt className="text-xs text-ink-muted">Lớp</dt>
          <dd className="font-medium">{t.className}</dd>
        </div>
        <div>
          <dt className="text-xs text-ink-muted">Cách tính</dt>
          <dd className="font-medium">{FEE_MODEL_LABELS[t.feeModel]}</dd>
        </div>
        <div>
          <dt className="text-xs text-ink-muted">Học phí lớp</dt>
          <dd className="font-medium">{feeLabel(t.feeModel, t.classFeeAmount, t.packageSessionCount)}</dd>
        </div>
        <div>
          <dt className="text-xs text-ink-muted">Học viên này</dt>
          <dd className={`font-semibold ${custom ? 'text-primary' : ''}`}>
            {feeLabel(t.feeModel, t.effectiveFeeAmount, t.packageSessionCount)}
            {prepaid && t.prepaid && (
              <span className="block text-xs font-normal text-ink-muted">
                {t.prepaid.remainingSessions < 0 ? `Nợ ${-t.prepaid.remainingSessions} buổi` : `Còn ${t.prepaid.remainingSessions} buổi`}
              </span>
            )}
          </dd>
        </div>
      </dl>
      <Tabs tabs={tabs} value={tab} onChange={setTab} />
      {tab === 'fee' && <FeeSection t={t} />}
      {tab === 'price' && <PriceChangeSection t={t} />}
      {tab === 'sessions' && <SessionsSection t={t} />}
      {tab === 'package' && prepaid && t.prepaid && <PackageSection t={t} />}
    </div>
  )
}

/** Per-student tuition: custom fee, increases/discounts, +/- sessions, prepaid package balance. */
export default function EnrollmentTuitionModal({ entry, onClose }) {
  return (
    <Modal
      open={!!entry}
      onClose={onClose}
      size="lg"
      title={`Học phí riêng · ${entry?.displayName ?? ''}`}
      subtitle="Các thay đổi áp dụng cho phiếu học phí lập từ bây giờ."
    >
      {entry && <TuitionPanel key={entry.enrollmentId} enrollmentId={entry.enrollmentId} />}
    </Modal>
  )
}
