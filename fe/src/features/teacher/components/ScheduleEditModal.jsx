import { useMemo } from 'react'
import { useFieldArray, useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { Plus, Trash2 } from 'lucide-react'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Field, Input, Select } from '../../../components/ui/Field.jsx'
import { useUpdateSchedule } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { conflictMessage } from '../scheduleConflicts.js'
import { DAY_LABELS, isoDate, shortTime } from '../../../lib/format.js'

/** Replace the weekly timetable from a date; past and already-marked sessions are kept. */
export default function ScheduleEditModal({ open, onClose, classroom }) {
  const update = useUpdateSchedule(classroom.id)
  const values = useMemo(
    () => ({
      effectiveFrom: isoDate(new Date()),
      slots: classroom.weeklySlots.map((s) => ({
        dayOfWeek: s.dayOfWeek,
        startTime: shortTime(s.startTime),
        endTime: shortTime(s.endTime),
      })),
    }),
    [classroom],
  )
  const { register, control, handleSubmit } = useForm({ values })
  const slots = useFieldArray({ control, name: 'slots' })

  const onSubmit = (v) =>
    update.mutate(
      { effectiveFrom: v.effectiveFrom, slots: v.slots.map((s) => ({ ...s, dayOfWeek: Number(s.dayOfWeek) })) },
      {
        onSuccess: (saved) => {
          if (saved?.scheduleConflicts?.length) {
            toast.warning(`Đã cập nhật lịch học. ${conflictMessage(saved.scheduleConflicts)}`, { duration: 8000 })
          } else {
            toast.success('Đã cập nhật lịch học')
          }
          onClose()
        },
        onError: (error) => toast.error(errorMessage(error)),
      },
    )

  return (
    <Modal
      open={open}
      onClose={onClose}
      title="Sửa lịch học hằng tuần"
      subtitle="Các buổi đã qua hoặc đã điểm danh được giữ nguyên; buổi tương lai (kể cả buổi đã dời giờ) được sắp xếp lại theo lịch mới."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)} disabled={update.isPending}>
            Lưu lịch mới
          </Button>
        </>
      }
    >
      <form className="flex flex-col gap-4" onSubmit={handleSubmit(onSubmit)} noValidate>
        <Field label="Áp dụng từ ngày" required className="md:max-w-xs">
          {(id) => <Input id={id} type="date" min={isoDate(new Date())} {...register('effectiveFrom', { required: true })} />}
        </Field>
        {slots.fields.map((slot, index) => (
          <div
            key={slot.id}
            className="grid grid-cols-[1fr_1fr_auto] items-end gap-2 rounded-md bg-app/70 p-3 md:grid-cols-[1.2fr_1fr_1fr_auto]"
          >
            <Field label="Thứ" className="col-span-3 md:col-span-1">
              {(id) => (
                <Select id={id} {...register(`slots.${index}.dayOfWeek`)}>
                  {Object.entries(DAY_LABELS).map(([value, label]) => (
                    <option key={value} value={value}>
                      {label}
                    </option>
                  ))}
                </Select>
              )}
            </Field>
            <Field label="Bắt đầu">{(id) => <Input id={id} type="time" {...register(`slots.${index}.startTime`)} />}</Field>
            <Field label="Kết thúc">{(id) => <Input id={id} type="time" {...register(`slots.${index}.endTime`)} />}</Field>
            <Button
              variant="danger-ghost"
              size="icon"
              onClick={() => slots.remove(index)}
              disabled={slots.fields.length === 1}
              aria-label="Xoá buổi"
            >
              <Trash2 className="size-4" strokeWidth={1.5} />
            </Button>
          </div>
        ))}
        <Button
          variant="secondary"
          size="sm"
          className="self-start"
          onClick={() => slots.append({ dayOfWeek: 1, startTime: '18:00', endTime: '19:30' })}
        >
          <Plus className="size-4" strokeWidth={1.5} /> Thêm buổi trong tuần
        </Button>
      </form>
    </Modal>
  )
}
