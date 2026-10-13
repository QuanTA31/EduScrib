import { useForm, useWatch } from 'react-hook-form'
import { toast } from 'sonner'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Field, Input, Select } from '../../../components/ui/Field.jsx'
import { useCreateSession } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { date, dateTime, isoDate } from '../../../lib/format.js'

/** Add an extra lesson or a makeup lesson (linked to a cancelled session). Overlaps are a warning only. */
export default function SessionFormModal({ open, onClose, classId, cancelledSessions = [] }) {
  const create = useCreateSession(classId)
  const { register, control, handleSubmit, formState } = useForm({
    defaultValues: {
      sessionType: 'EXTRA',
      date: isoDate(new Date()),
      startTime: '18:00',
      endTime: '19:30',
      lessonTopic: '',
      location: '',
      makeupForSessionId: '',
    },
  })
  const type = useWatch({ control, name: 'sessionType' })

  const onSubmit = (v) =>
    create.mutate(
      { ...v, makeupForSessionId: v.sessionType === 'MAKEUP' ? Number(v.makeupForSessionId) : null, lessonTopic: v.lessonTopic || null,
        location: v.location.trim() || null,
      },
      {
        onSuccess: (result) => {
          if (result.conflicts.length) {
            toast.warning(
              `Đã thêm buổi học, nhưng trùng giờ với: ${result.conflicts.map((c) => `${c.className} (${dateTime(c.startsAt)})`).join(', ')}`,
            )
          } else {
            toast.success('Đã thêm buổi học')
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
      title="Thêm buổi học"
      subtitle="Buổi dạy thêm ngoài lịch hoặc buổi dạy bù cho buổi đã nghỉ."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)} disabled={create.isPending}>
            Thêm buổi
          </Button>
        </>
      }
    >
      <form className="grid grid-cols-1 gap-4 md:grid-cols-2" onSubmit={handleSubmit(onSubmit)} noValidate>
        <Field label="Loại buổi" className="md:col-span-2">
          {(id) => (
            <Select id={id} {...register('sessionType')}>
              <option value="EXTRA">Buổi dạy thêm</option>
              <option value="MAKEUP" disabled={!cancelledSessions.length}>
                Buổi dạy bù {cancelledSessions.length ? '' : '(chưa có buổi nào bị huỷ)'}
              </option>
            </Select>
          )}
        </Field>
        {type === 'MAKEUP' && (
          <Field
            label="Dạy bù cho buổi"
            className="md:col-span-2"
            required
            error={formState.errors.makeupForSessionId && 'Chọn buổi cần dạy bù'}
          >
            {(id) => (
              <Select id={id} {...register('makeupForSessionId', { required: type === 'MAKEUP' })}>
                <option value="">— Chọn buổi đã huỷ —</option>
                {cancelledSessions.map((s) => (
                  <option key={s.id} value={s.id}>
                    {date(s.startsAt)} {s.cancellationReason ? `· ${s.cancellationReason}` : ''}
                  </option>
                ))}
              </Select>
            )}
          </Field>
        )}
        <Field label="Ngày học" required>
          {(id) => <Input id={id} type="date" {...register('date', { required: true })} />}
        </Field>
        <div className="grid grid-cols-2 gap-3">
          <Field label="Bắt đầu">{(id) => <Input id={id} type="time" {...register('startTime', { required: true })} />}</Field>
          <Field label="Kết thúc">{(id) => <Input id={id} type="time" {...register('endTime', { required: true })} />}</Field>
        </div>
        <Field label="Nội dung">{(id) => <Input id={id} {...register('lessonTopic')} />}</Field>
        <Field label="Phòng học" hint="Để trống để dùng địa điểm của lớp">
          {(id) => <Input id={id} maxLength={200} {...register('location')} />}
        </Field>
      </form>
    </Modal>
  )
}
