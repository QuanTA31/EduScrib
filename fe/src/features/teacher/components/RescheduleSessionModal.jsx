import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Field, Input } from '../../../components/ui/Field.jsx'
import { useRescheduleSession } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { date, dateTime, day } from '../../../lib/format.js'

/** Move one session to another date/time. Overlaps with other sessions are a warning only. */
export default function RescheduleSessionModal({ session, onClose, onDone }) {
  const reschedule = useRescheduleSession()
  const { register, handleSubmit } = useForm({
    defaultValues: {
      date: day(session.startsAt).format('YYYY-MM-DD'),
      startTime: day(session.startsAt).format('HH:mm'),
      endTime: day(session.endsAt).format('HH:mm'),
    },
  })

  const onSubmit = (v) =>
    reschedule.mutate(
      { id: session.id, ...v },
      {
        onSuccess: (result) => {
          if (result.conflicts.length) {
            toast.warning(
              `Đã dời buổi học, nhưng trùng giờ với: ${result.conflicts.map((c) => `${c.className} (${dateTime(c.startsAt)})`).join(', ')}`,
              { duration: 8000 },
            )
          } else {
            toast.success('Đã dời buổi học')
          }
          onDone()
        },
        onError: (error) => toast.error(errorMessage(error)),
      },
    )

  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title="Dời giờ buổi học"
      subtitle={`${session.className} · hiện tại ${date(session.startsAt)}`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)} disabled={reschedule.isPending}>
            Dời buổi
          </Button>
        </>
      }
    >
      <form className="flex flex-col gap-4" onSubmit={handleSubmit(onSubmit)} noValidate>
        <Field label="Ngày học" required>
          {(id) => <Input id={id} type="date" {...register('date', { required: true })} />}
        </Field>
        <div className="grid grid-cols-2 gap-3">
          <Field label="Bắt đầu" required>
            {(id) => <Input id={id} type="time" {...register('startTime', { required: true })} />}
          </Field>
          <Field label="Kết thúc" required>
            {(id) => <Input id={id} type="time" {...register('endTime', { required: true })} />}
          </Field>
        </div>
      </form>
    </Modal>
  )
}
