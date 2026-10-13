import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import dayjs from 'dayjs'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Field, Input, Select } from '../../../components/ui/Field.jsx'
import { useClasses, useGenerateInvoices } from '../api.js'
import { errorMessage } from '../../../lib/api.js'

/** "2 đang tạm nghỉ, 1 không có buổi tính tiền" — skip reasons with a non-zero count (missing fields = 0). */
const skipReasons = (r) =>
  [
    [r.skippedExisting, 'đã có phiếu trùng/chồng kỳ'],
    [r.skippedPaused, 'đang tạm nghỉ'],
    [r.skippedNoCharge, 'không có buổi tính tiền'],
    [r.skippedPackageBalance, 'còn buổi trong gói'],
  ]
    .filter(([count]) => count > 0)
    .map(([count, label]) => `${count} ${label}`)
    .join(', ')

/** First and last day (YYYY-MM-DD) of the month containing `day`. */
const monthRange = (day) => ({
  periodStart: day.startOf('month').format('YYYY-MM-DD'),
  periodEnd: day.endOf('month').format('YYYY-MM-DD'),
})

/** Shows the generation result: totals, classes involved, and classes skipped for lacking a tuition policy. */
const reportResult = (result, allClasses) => {
  const reasons = skipReasons(result)
  const classes = result.classes ?? []
  const billedClasses = classes.filter((c) => c.created > 0).length
  if (result.created > 0) {
    const where = allClasses ? ` ở ${billedClasses} lớp` : ''
    toast.success(`Đã tạo ${result.created} phiếu nháp${where}${reasons ? ` · bỏ qua: ${reasons}` : ''}`)
  } else if (!result.skipped) toast.info('Không có học viên nào cần lập phiếu trong kỳ này')
  else toast.info(`Không có phiếu mới — bỏ qua: ${reasons || `${result.skipped} học viên`}`)
  const noPolicy = classes.filter((c) => c.noPolicy).map((c) => c.className)
  if (noPolicy.length) toast.warning(`Chưa thiết lập học phí: ${noPolicy.join(', ')}`)
}

/** Creates draft invoices for one period, for one class or every open class (computed from attendance). */
export default function GenerateInvoicesModal({ open, onClose, defaultClassId }) {
  const classes = useClasses()
  const generate = useGenerateInvoices()
  const { register, handleSubmit, setValue } = useForm({
    values: { classId: defaultClassId ?? '', ...monthRange(dayjs().subtract(1, 'month')) },
  })

  /** Fills the period with a whole month (previous or current). */
  const pickMonth = (day) => {
    const range = monthRange(day)
    setValue('periodStart', range.periodStart)
    setValue('periodEnd', range.periodEnd)
  }

  const onSubmit = (v) =>
    generate.mutate(v, {
      onSuccess: (result) => {
        reportResult(result, !v.classId)
        onClose()
      },
      onError: (e) => toast.error(errorMessage(e)),
    })

  return (
    <Modal
      open={open}
      onClose={onClose}
      title="Lập phiếu học phí theo kỳ"
      subtitle="Hệ thống tính từ điểm danh, điều chỉnh số buổi và giảm giá. Phiếu ở trạng thái nháp để bạn kiểm tra trước khi phát hành."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)} disabled={generate.isPending}>
            Tạo phiếu nháp
          </Button>
        </>
      }
    >
      <form className="grid grid-cols-1 gap-4 md:grid-cols-2" onSubmit={handleSubmit(onSubmit)} noValidate>
        <Field
          label="Lớp"
          className="md:col-span-2"
          hint="“Tất cả lớp đang mở” gồm lớp đang học và tạm dừng; lớp chưa thiết lập học phí sẽ được bỏ qua."
        >
          {(id) => (
            <Select id={id} {...register('classId')}>
              <option value="">Tất cả lớp đang mở</option>
              {classes.data
                ?.filter((c) => c.classStatus !== 'CANCELLED')
                .map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.className}
                  </option>
                ))}
            </Select>
          )}
        </Field>
        <div className="flex flex-wrap gap-2 md:col-span-2">
          <Button type="button" variant="soft" size="sm" onClick={() => pickMonth(dayjs().subtract(1, 'month'))}>
            Tháng trước
          </Button>
          <Button type="button" variant="soft" size="sm" onClick={() => pickMonth(dayjs())}>
            Tháng này
          </Button>
        </div>
        <Field label="Từ ngày" required>
          {(id) => <Input id={id} type="date" {...register('periodStart', { required: true })} />}
        </Field>
        <Field label="Đến ngày" required>
          {(id) => <Input id={id} type="date" {...register('periodEnd', { required: true })} />}
        </Field>
      </form>
    </Modal>
  )
}
