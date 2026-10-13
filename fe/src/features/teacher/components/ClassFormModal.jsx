import { useMemo } from 'react'
import { useFieldArray, useForm, useWatch } from 'react-hook-form'
import { toast } from 'sonner'
import { Plus, Trash2 } from 'lucide-react'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Checkbox, Field, Input, Select, Textarea } from '../../../components/ui/Field.jsx'
import { useCreateClass, useSubjects, useUpdateClass } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { conflictMessage } from '../scheduleConflicts.js'
import { DAY_LABELS, FEE_MODEL_LABELS, isoDate, shortTime } from '../../../lib/format.js'

const toForm = (c) =>
  c
    ? {
        className: c.className,
        subjectName: c.subjectName ?? '',
        gradeLevel: c.gradeLevel ?? '',
        capacity: c.capacity ?? '',
        startDate: c.startDate,
        endDate: c.endDate ?? '',
        defaultMeetingUrl: c.defaultMeetingUrl ?? '',
        location: c.location ?? '',
        publicDescription: c.publicDescription ?? '',
        internalDescription: c.internalDescription ?? '',
        listedPublicly: c.listedPublicly,
        showsFeePublicly: c.showsFeePublicly,
        acceptingJoinRequests: c.acceptingJoinRequests,
        weeklySlots: [],
        feeModel: c.tuitionPolicy?.feeModel ?? 'PER_SESSION',
        feeAmount: c.tuitionPolicy?.feeAmount ?? '',
        packageSessionCount: c.tuitionPolicy?.packageSessionCount ?? '',
        chargesUnexcusedAbsence: c.tuitionPolicy?.chargesUnexcusedAbsence ?? false,
        chargesExcusedAbsence: c.tuitionPolicy?.chargesExcusedAbsence ?? false,
        paymentDueDays: c.tuitionPolicy?.paymentDueDays ?? 7,
        earlyDiscountType: c.tuitionPolicy?.earlyDiscountType ?? '',
        earlyDiscountValue: c.tuitionPolicy?.earlyDiscountValue ?? '',
        earlyDiscountDays: c.tuitionPolicy?.earlyDiscountDays ?? 5,
      }
    : {
        className: '',
        subjectName: '',
        gradeLevel: '',
        capacity: '',
        startDate: isoDate(new Date()),
        endDate: '',
        defaultMeetingUrl: '',
        location: '',
        publicDescription: '',
        internalDescription: '',
        listedPublicly: false,
        showsFeePublicly: false,
        acceptingJoinRequests: true,
        weeklySlots: [{ dayOfWeek: 2, startTime: '18:00', endTime: '19:30' }],
        feeModel: 'PER_SESSION',
        feeAmount: 150000,
        packageSessionCount: 10,
        chargesUnexcusedAbsence: false,
        chargesExcusedAbsence: false,
        paymentDueDays: 7,
        earlyDiscountType: '',
        earlyDiscountValue: '',
        earlyDiscountDays: 5,
      }

/** Create a class together with its weekly timetable and tuition rule, or edit class info + tuition. */
export default function ClassFormModal({ open, onClose, classroom, onSaved }) {
  const editing = !!classroom
  const subjects = useSubjects()
  const create = useCreateClass()
  const update = useUpdateClass(classroom?.id)
  const values = useMemo(() => toForm(classroom), [classroom])
  const { register, control, handleSubmit, formState } = useForm({ values })
  const slots = useFieldArray({ control, name: 'weeklySlots' })
  const feeModel = useWatch({ control, name: 'feeModel' })
  const earlyType = useWatch({ control, name: 'earlyDiscountType' })
  const errors = formState.errors

  const onSubmit = (v) => {
    const body = {
      className: v.className,
      subjectName: v.subjectName || null,
      gradeLevel: v.gradeLevel || null,
      capacity: v.capacity ? Number(v.capacity) : null,
      startDate: v.startDate,
      endDate: v.endDate || null,
      defaultMeetingUrl: v.defaultMeetingUrl || null,
      location: v.location.trim() || null,
      publicDescription: v.publicDescription || null,
      internalDescription: v.internalDescription || null,
      listedPublicly: v.listedPublicly,
      showsFeePublicly: v.showsFeePublicly,
      acceptingJoinRequests: v.acceptingJoinRequests,
      weeklySlots: editing ? null : v.weeklySlots.map((s) => ({ ...s, dayOfWeek: Number(s.dayOfWeek) })),
      tuitionPolicy: {
        feeModel: v.feeModel,
        feeAmount: Number(v.feeAmount),
        packageSessionCount: v.feeModel === 'PREPAID_PACKAGE' ? Number(v.packageSessionCount) : null,
        chargesUnexcusedAbsence: v.chargesUnexcusedAbsence,
        chargesExcusedAbsence: v.chargesExcusedAbsence,
        paymentDueDays: Number(v.paymentDueDays),
        // All three set, or all null for no early-payment discount
        earlyDiscountType: v.earlyDiscountType || null,
        earlyDiscountValue: v.earlyDiscountType ? Number(v.earlyDiscountValue) : null,
        earlyDiscountDays: v.earlyDiscountType ? Number(v.earlyDiscountDays) : null,
      },
    }
    const mutation = editing ? update : create
    mutation.mutate(body, {
      onSuccess: (saved) => {
        const saveMessage = editing ? 'Đã cập nhật lớp học' : 'Đã tạo lớp và lịch học'
        if (saved?.scheduleConflicts?.length) {
          toast.warning(`${saveMessage}. ${conflictMessage(saved.scheduleConflicts)}`, { duration: 8000 })
        } else {
          toast.success(saveMessage)
        }
        onSaved?.(saved)
        onClose()
      },
      onError: (error) => toast.error(errorMessage(error)),
    })
  }

  const pending = create.isPending || update.isPending

  return (
    <Modal
      open={open}
      onClose={onClose}
      size="lg"
      title={editing ? 'Sửa thông tin lớp' : 'Tạo lớp học mới'}
      subtitle={editing ? 'Đổi lịch tuần ở mục "Lịch tuần" của lớp.' : 'Tạo lớp sẽ tạo luôn lịch học hằng tuần và các buổi học.'}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)} disabled={pending}>
            {pending ? 'Đang lưu…' : editing ? 'Lưu thay đổi' : 'Tạo lớp'}
          </Button>
        </>
      }
    >
      <form onSubmit={handleSubmit(onSubmit)} className="flex flex-col gap-6" noValidate>
        <fieldset className="grid grid-cols-1 gap-4 md:grid-cols-2">
          <legend className="mb-3 text-xs font-semibold uppercase tracking-wide text-ink-muted">Thông tin lớp</legend>
          <Field label="Tên lớp" error={errors.className?.message} required className="md:col-span-2">
            {(id) => <Input id={id} placeholder="VD: Toán 6A" {...register('className', { required: 'Vui lòng nhập tên lớp' })} />}
          </Field>
          <Field label="Môn học">
            {(id) => (
              <>
                <Input id={id} list="subject-options" placeholder="VD: Toán" {...register('subjectName')} />
                <datalist id="subject-options">
                  {subjects.data?.map((s) => (
                    <option key={s} value={s} />
                  ))}
                </datalist>
              </>
            )}
          </Field>
          <Field label="Cấp độ / khối">{(id) => <Input id={id} placeholder="VD: Lớp 6" {...register('gradeLevel')} />}</Field>
          <Field label="Ngày bắt đầu" required error={errors.startDate?.message}>
            {(id) => <Input id={id} type="date" {...register('startDate', { required: 'Chọn ngày bắt đầu' })} />}
          </Field>
          <Field label="Ngày kết thúc" hint="Để trống nếu lớp học không giới hạn thời gian">
            {(id) => <Input id={id} type="date" {...register('endDate')} />}
          </Field>
          <Field label="Sĩ số tối đa">
            {(id) => <Input id={id} type="number" min="1" inputMode="numeric" {...register('capacity')} />}
          </Field>
          <Field label="Link phòng học online">
            {(id) => <Input id={id} type="url" placeholder="https://meet.google.com/…" {...register('defaultMeetingUrl')} />}
          </Field>
          <Field label="Địa điểm / phòng học" hint="Hiện trên lịch học và lịch iCal; mỗi buổi có thể đổi riêng" className="md:col-span-2">
            {(id) => <Input id={id} maxLength={200} placeholder="VD: Phòng 402 • Cơ sở 1" {...register('location')} />}
          </Field>
        </fieldset>

        {!editing && (
          <fieldset>
            <legend className="mb-3 text-xs font-semibold uppercase tracking-wide text-ink-muted">Lịch học hằng tuần</legend>
            <div className="flex flex-col gap-3">
              {slots.fields.map((slot, index) => (
                <div
                  key={slot.id}
                  className="grid grid-cols-[1fr_auto] items-end gap-2 rounded-md bg-app/70 p-3 md:grid-cols-[1.2fr_1fr_1fr_auto]"
                >
                  <Field label="Thứ" className="col-span-2 md:col-span-1">
                    {(id) => (
                      <Select id={id} {...register(`weeklySlots.${index}.dayOfWeek`)}>
                        {Object.entries(DAY_LABELS).map(([value, label]) => (
                          <option key={value} value={value}>
                            {label}
                          </option>
                        ))}
                      </Select>
                    )}
                  </Field>
                  <Field label="Bắt đầu">
                    {(id) => <Input id={id} type="time" {...register(`weeklySlots.${index}.startTime`, { required: true })} />}
                  </Field>
                  <Field label="Kết thúc">
                    {(id) => <Input id={id} type="time" {...register(`weeklySlots.${index}.endTime`, { required: true })} />}
                  </Field>
                  <Button
                    variant="danger-ghost"
                    size="icon"
                    onClick={() => slots.remove(index)}
                    disabled={slots.fields.length === 1}
                    aria-label="Xoá buổi này"
                    className="col-start-2 row-start-2 md:col-start-auto md:row-start-auto"
                  >
                    <Trash2 className="size-4" strokeWidth={1.5} />
                  </Button>
                </div>
              ))}
              <Button
                variant="secondary"
                size="sm"
                className="self-start"
                onClick={() => slots.append({ dayOfWeek: 5, startTime: shortTime('18:00'), endTime: shortTime('19:30') })}
              >
                <Plus className="size-4" strokeWidth={1.5} /> Thêm buổi trong tuần
              </Button>
            </div>
          </fieldset>
        )}

        <fieldset className="grid grid-cols-1 gap-4 md:grid-cols-2">
          <legend className="mb-3 text-xs font-semibold uppercase tracking-wide text-ink-muted">Học phí</legend>
          <Field label="Cách tính">
            {(id) => (
              <Select id={id} {...register('feeModel')}>
                {Object.entries(FEE_MODEL_LABELS).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          <Field
            label={feeModel === 'MONTHLY' ? 'Học phí mỗi tháng (đ)' : feeModel === 'PER_SESSION' ? 'Học phí mỗi buổi (đ)' : 'Giá gói (đ)'}
            error={errors.feeAmount?.message}
            required
          >
            {(id) => (
              <Input
                id={id}
                type="number"
                min="0"
                step="1000"
                inputMode="numeric"
                {...register('feeAmount', { required: 'Nhập học phí' })}
              />
            )}
          </Field>
          {feeModel === 'PREPAID_PACKAGE' && (
            <Field label="Số buổi trong gói" required>
              {(id) => <Input id={id} type="number" min="1" {...register('packageSessionCount', { required: true })} />}
            </Field>
          )}
          <Field label="Hạn đóng (số ngày sau khi phát hành phiếu)">
            {(id) => <Input id={id} type="number" min="0" max="90" {...register('paymentDueDays')} />}
          </Field>
          {feeModel === 'PER_SESSION' && (
            <div className="md:col-span-2">
              <p className="mb-1 text-sm font-medium">Buổi vắng có tính tiền không?</p>
              <p className="mb-2 text-xs text-ink-muted">
                Mặc định không trừ tiền buổi vắng. Bạn có thể giảm/điều chỉnh riêng cho từng học viên.
              </p>
              <Checkbox label="Tính tiền buổi vắng không phép" {...register('chargesUnexcusedAbsence')} />
              <Checkbox label="Tính tiền buổi vắng có phép" {...register('chargesExcusedAbsence')} />
            </div>
          )}
          {feeModel === 'PREPAID_PACKAGE' && (
            <div className="md:col-span-2">
              <p className="mb-1 text-sm font-medium">Buổi vắng có trừ vào gói không?</p>
              <p className="mb-2 text-xs text-ink-muted">
                Mặc định buổi vắng không trừ vào gói. Bạn có thể chỉnh riêng cho từng học viên.
              </p>
              <Checkbox label="Trừ buổi vắng không phép vào gói" {...register('chargesUnexcusedAbsence')} />
              <Checkbox label="Trừ buổi vắng có phép vào gói" {...register('chargesExcusedAbsence')} />
            </div>
          )}
          <div className="grid grid-cols-1 gap-4 rounded-2xl bg-[#f1f5f9] p-4 md:col-span-2 md:grid-cols-3">
            <div className="md:col-span-3">
              <p className="text-sm font-semibold">Ưu đãi đóng sớm</p>
              <p className="text-xs text-ink-muted">Áp dụng khi phát hành phiếu: học viên đóng đủ trong số ngày này được giảm, VietQR dùng số tiền đã giảm.</p>
            </div>
            <Field label="Loại ưu đãi">
              {(id) => (
                <Select id={id} {...register('earlyDiscountType')}>
                  <option value="">Không áp dụng</option>
                  <option value="PERCENTAGE">Giảm theo %</option>
                  <option value="FIXED_AMOUNT">Giảm số tiền</option>
                </Select>
              )}
            </Field>
            {earlyType && (
              <>
                <Field label={earlyType === 'PERCENTAGE' ? 'Mức giảm (%)' : 'Số tiền giảm (đ)'} error={errors.earlyDiscountValue?.message} required>
                  {(id) => (
                    <Input
                      id={id}
                      type="number"
                      min="1"
                      max={earlyType === 'PERCENTAGE' ? 100 : undefined}
                      step={earlyType === 'PERCENTAGE' ? 1 : 1000}
                      inputMode="numeric"
                      {...register('earlyDiscountValue', {
                        required: 'Nhập mức ưu đãi',
                        min: { value: 1, message: 'Mức ưu đãi phải lớn hơn 0' },
                        validate: (value) => earlyType !== 'PERCENTAGE' || Number(value) <= 100 || 'Tối đa 100%',
                      })}
                    />
                  )}
                </Field>
                <Field label="Đóng trong vòng (ngày)" hint="Tính từ ngày phát hành phiếu">
                  {(id) => <Input id={id} type="number" min="0" max="90" inputMode="numeric" {...register('earlyDiscountDays')} />}
                </Field>
              </>
            )}
          </div>
        </fieldset>

        <fieldset className="grid gap-4">
          <legend className="mb-3 text-xs font-semibold uppercase tracking-wide text-ink-muted">Hiển thị & tuyển sinh</legend>
          <Field label="Giới thiệu công khai" hint="Hiện trên trang cá nhân của bạn">
            {(id) => <Textarea id={id} {...register('publicDescription')} />}
          </Field>
          <Field label="Ghi chú nội bộ" hint="Chỉ bạn nhìn thấy">
            {(id) => <Textarea id={id} rows={2} {...register('internalDescription')} />}
          </Field>
          <div>
            <Checkbox label="Hiện lớp trên trang cá nhân" {...register('listedPublicly')} />
            <Checkbox label="Hiện học phí trên trang cá nhân" {...register('showsFeePublicly')} />
            <Checkbox
              label="Nhận yêu cầu vào lớp bằng mã lớp"
              description="Học viên đã đăng nhập nhập mã lớp, bạn duyệt trước khi vào lớp."
              {...register('acceptingJoinRequests')}
            />
          </div>
        </fieldset>
      </form>
    </Modal>
  )
}
