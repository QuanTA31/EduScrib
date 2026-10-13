import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { Plus, TicketPercent, Trash2 } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import Modal from '../../../components/ui/Modal.jsx'
import { Card, CardHeader } from '../../../components/ui/Card.jsx'
import { Field, Input, Select } from '../../../components/ui/Field.jsx'
import { QueryState } from '../../../components/ui/Feedback.jsx'
import { useAddClassDiscount, useClassDiscounts, useRemoveClassDiscount } from '../classDiscountApi.js'
import { errorMessage } from '../../../lib/api.js'
import { DISCOUNT_TYPE } from '../../../lib/labels.js'
import { date, isoDate, money } from '../../../lib/format.js'

const valueText = (type, value) => (type === 'PERCENTAGE' ? `${value}%` : type === 'FREE_SESSIONS' ? `${value} buổi` : money(value))
const EMPTY = () => ({ discountType: 'PERCENTAGE', discountValue: 10, reason: '', validFrom: isoDate(new Date()), validUntil: '' })

/** Form for a new class-wide discount. */
function AddClassDiscountModal({ classId, feeModel, onClose }) {
  const add = useAddClassDiscount(classId)
  // Free sessions only make sense when the class bills per session (unknown fee model: keep every option)
  const types =
    feeModel && feeModel !== 'PER_SESSION'
      ? Object.fromEntries(Object.entries(DISCOUNT_TYPE).filter(([value]) => value !== 'FREE_SESSIONS'))
      : DISCOUNT_TYPE
  const { register, handleSubmit, formState } = useForm({ defaultValues: EMPTY() })
  const submit = (v) =>
    add.mutate(
      {
        discountType: v.discountType,
        discountValue: Number(v.discountValue),
        reason: v.reason || null,
        validFrom: v.validFrom,
        validUntil: v.validUntil || null,
      },
      { onSuccess: () => (toast.success('Đã thêm giảm giá cho cả lớp'), onClose()), onError: (e) => toast.error(errorMessage(e)) },
    )
  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title="Giảm giá cho cả lớp"
      subtitle="Áp dụng cho mọi học viên của lớp, trên các phiếu lập sau này có kỳ nằm trong khoảng ngày. Phiếu đã lập không đổi."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" form="class-discount-form" type="submit" disabled={add.isPending}>
            Thêm giảm giá
          </Button>
        </>
      }
    >
      <form id="class-discount-form" className="flex flex-col gap-3" onSubmit={handleSubmit(submit)}>
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <Field label="Cách tính">
            {(id) => (
              <Select id={id} {...register('discountType')}>
                {Object.entries(types).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          <Field label="Giá trị" required error={formState.errors.discountValue && 'Nhập giá trị lớn hơn 0'}>
            {(id) => <Input id={id} type="number" min="1" {...register('discountValue', { required: true, min: 1 })} />}
          </Field>
        </div>
        <Field label="Lý do" hint="VD: Ưu đãi khai giảng, giảm học phí tháng Tết">
          {(id) => <Input id={id} maxLength={500} {...register('reason')} />}
        </Field>
        <div className="grid grid-cols-2 gap-3">
          <Field label="Từ ngày" required>
            {(id) => <Input id={id} type="date" {...register('validFrom', { required: true })} />}
          </Field>
          <Field label="Đến ngày" hint="Để trống = không thời hạn">
            {(id) => <Input id={id} type="date" {...register('validUntil')} />}
          </Field>
        </div>
      </form>
    </Modal>
  )
}

/** Module 6: class-wide discounts shown above the class's invoices. */
export default function ClassDiscountsCard({ classId, feeModel, disabled }) {
  const discounts = useClassDiscounts(classId)
  const remove = useRemoveClassDiscount(classId)
  const [adding, setAdding] = useState(false)
  return (
    <Card>
      <CardHeader
        icon={TicketPercent}
        title="Giảm giá cả lớp"
        subtitle="Áp dụng cho mọi học viên khi lập phiếu; giảm riêng từng học viên đặt trong tab Học viên."
        actions={
          <Button variant="secondary" size="sm" onClick={() => setAdding(true)} disabled={disabled}>
            <Plus className="size-4" strokeWidth={1.5} /> Thêm giảm giá
          </Button>
        }
      />
      <QueryState query={discounts}>
        {(list) =>
          list.length === 0 ? (
            <p className="px-5 pb-5 text-sm text-ink-muted">Lớp chưa có giảm giá chung.</p>
          ) : (
            <ul className="flex flex-col gap-2 px-5 pb-5">
              {list.map((d) => (
                <li key={d.id} className="flex items-center justify-between gap-3 rounded-2xl bg-[#f1f5f9] px-4 py-2.5 text-sm">
                  <div className="min-w-0">
                    <p className="font-semibold text-ink">
                      − {valueText(d.discountType, d.discountValue)}{' '}
                      <span className="font-normal text-ink-muted">· {DISCOUNT_TYPE[d.discountType]}</span>
                    </p>
                    {d.discountType === 'FREE_SESSIONS' && feeModel && feeModel !== 'PER_SESSION' && (
                      <p className="text-xs text-ink-muted">(không áp dụng cho lớp theo tháng/gói)</p>
                    )}
                    <p className="text-xs text-ink-muted">
                      {d.reason ? `${d.reason} · ` : ''}từ {date(d.validFrom)}
                      {d.validUntil ? ` đến ${date(d.validUntil)}` : ' (không thời hạn)'}
                    </p>
                  </div>
                  <Button
                    variant="danger-ghost"
                    size="icon"
                    aria-label="Xoá giảm giá này"
                    onClick={() =>
                      window.confirm('Xoá giảm giá cả lớp này? Phiếu đã lập không đổi.') &&
                      remove.mutate(d.id, { onSuccess: () => toast.success('Đã xoá'), onError: (e) => toast.error(errorMessage(e)) })
                    }
                  >
                    <Trash2 className="size-4" strokeWidth={1.5} />
                  </Button>
                </li>
              ))}
            </ul>
          )
        }
      </QueryState>
      {adding && <AddClassDiscountModal classId={classId} feeModel={feeModel} onClose={() => setAdding(false)} />}
    </Card>
  )
}
