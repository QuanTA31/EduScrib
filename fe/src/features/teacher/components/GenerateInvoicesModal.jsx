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

/** Creates draft invoices for every student of a class for one period (computed from attendance). */
export default function GenerateInvoicesModal({ open, onClose, defaultClassId }) {
  const classes = useClasses()
  const generate = useGenerateInvoices()
  const lastMonth = dayjs().subtract(1, 'month')
  const { register, handleSubmit } = useForm({
    values: {
      classId: defaultClassId ?? '',
      periodStart: lastMonth.startOf('month').format('YYYY-MM-DD'),
      periodEnd: lastMonth.endOf('month').format('YYYY-MM-DD'),
    },
  })

  const onSubmit = (v) =>
    generate.mutate(
      { ...v, classId: Number(v.classId) },
      {
        onSuccess: (result) => {
          const reasons = skipReasons(result)
          if (result.created > 0) toast.success(`Đã tạo ${result.created} phiếu nháp${reasons ? ` · bỏ qua: ${reasons}` : ''}`)
          else if (!result.skipped) toast.info('Lớp chưa có học viên trong kỳ này')
          else toast.info(`Không có phiếu mới — bỏ qua: ${reasons || `${result.skipped} học viên`}`)
          onClose()
        },
        onError: (e) => toast.error(errorMessage(e)),
      },
    )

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
        <Field label="Lớp" required className="md:col-span-2">
          {(id) => (
            <Select id={id} {...register('classId', { required: true })}>
              <option value="">— Chọn lớp —</option>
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
