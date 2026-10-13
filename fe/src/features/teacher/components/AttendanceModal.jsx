import { useState } from 'react'
import { toast } from 'sonner'
import { Check, CheckCheck, MessageSquareText, X } from 'lucide-react'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import Avatar from '../../../components/ui/Avatar.jsx'
import { Input, Textarea, Field } from '../../../components/ui/Field.jsx'
import { EmptyState, SkeletonRows } from '../../../components/ui/Feedback.jsx'
import { useAttendance, useCancelSession, useMarkAttendance, useRestoreSession, useReviewAbsence, useUpdateSession } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { ABSENCE_STATUS, ATTENDANCE, SESSION_STATUS, SESSION_TYPE } from '../../../lib/labels.js'
import { date, time } from '../../../lib/format.js'

const OPTIONS = ['PRESENT', 'LATE', 'ABSENT_EXCUSED', 'ABSENT_UNEXCUSED']
const ACTIVE_STYLE = {
  PRESENT: 'border-success bg-success text-white',
  LATE: 'border-warning bg-warning text-white',
  ABSENT_EXCUSED: 'border-info bg-info text-white',
  ABSENT_UNEXCUSED: 'border-danger bg-danger text-white',
}

/** Mark attendance for one session, edit lesson topic/notes, cancel or restore the session. */
export default function AttendanceModal({ session, onClose }) {
  if (!session) return <Modal open={false} onClose={onClose} title="" />
  // Remount per session so local edits start from that session's data
  return <AttendanceDialog key={session.id} session={session} onClose={onClose} />
}

function AttendanceDialog({ session, onClose }) {
  const open = !!session
  const roster = useAttendance(session.id)
  const mark = useMarkAttendance(session.id)
  const updateSession = useUpdateSession()
  const cancelSession = useCancelSession()
  const restoreSession = useRestoreSession()
  const reviewAbsence = useReviewAbsence()
  // Only the teacher's changes are kept here; saved values come from the roster query
  const [edits, setEdits] = useState({})
  const [topic, setTopic] = useState(session.lessonTopic ?? '')
  const [note, setNote] = useState(session.teacherNote ?? '')
  const [location, setLocation] = useState(session.location ?? '')
  const [cancelReason, setCancelReason] = useState('')
  const [confirmCancel, setConfirmCancel] = useState(false)

  const statuses = Object.fromEntries((roster.data ?? []).map((r) => [r.enrollmentId, edits[r.enrollmentId] ?? r.status ?? null]))
  const setStatuses = (updater) => setEdits((prev) => ({ ...prev, ...updater(statuses) }))

  const cancelled = session.sessionStatus === 'CANCELLED'
  const markAllPresent = () => setStatuses((prev) => Object.fromEntries(Object.keys(prev).map((k) => [k, 'PRESENT'])))
  const unmarked = Object.values(statuses).filter((s) => !s).length

  const save = async () => {
    try {
      if (topic !== (session.lessonTopic ?? '') || note !== (session.teacherNote ?? '') || location !== (session.location ?? '')) {
        await updateSession.mutateAsync({
          id: session.id,
          lessonTopic: topic || null,
          teacherNote: note || null,
          meetingUrl: session.meetingUrl,
          location: location.trim() || null,
        })
      }
      const items = Object.entries(statuses)
        .filter(([, status]) => status)
        .map(([enrollmentId, status]) => ({ enrollmentId: Number(enrollmentId), status }))
      if (items.length) await mark.mutateAsync(items)
      toast.success('Đã lưu điểm danh')
      onClose()
    } catch (error) {
      toast.error(errorMessage(error))
    }
  }

  const review = (request, approve) =>
    reviewAbsence.mutate(
      { id: request.id, approve, note: null },
      {
        onSuccess: () => toast.success(approve ? 'Đã duyệt đơn xin nghỉ' : 'Đã từ chối đơn xin nghỉ'),
        onError: (e) => toast.error(errorMessage(e)),
      },
    )

  return (
    <Modal
      open={open}
      onClose={onClose}
      size="lg"
      title={`${session.className} · ${date(session.startsAt)}`}
      subtitle={[`${time(session.startsAt)}–${time(session.endsAt)}`, SESSION_TYPE[session.sessionType], session.location].filter(Boolean).join(' · ')}
      footer={
        cancelled ? (
          <Button variant="secondary" onClick={() => restoreSession.mutate(session.id, { onSuccess: onClose })}>
            Khôi phục buổi học
          </Button>
        ) : (
          <>
            {confirmCancel ? (
              <div className="flex flex-1 flex-col gap-2 md:flex-row md:items-center">
                <Input
                  value={cancelReason}
                  onChange={(e) => setCancelReason(e.target.value)}
                  placeholder="Lý do nghỉ (tuỳ chọn)"
                  aria-label="Lý do nghỉ"
                />
                <Button
                  variant="danger"
                  onClick={() =>
                    cancelSession.mutate(
                      { id: session.id, reason: cancelReason || null },
                      { onSuccess: () => (toast.success('Đã huỷ buổi học'), onClose()), onError: (e) => toast.error(errorMessage(e)) },
                    )
                  }
                >
                  Xác nhận huỷ
                </Button>
              </div>
            ) : (
              session.attendanceCount === 0 && (
                <Button variant="danger-ghost" onClick={() => setConfirmCancel(true)} className="md:mr-auto">
                  Huỷ buổi học
                </Button>
              )
            )}
            <Button variant="secondary" onClick={onClose}>
              Đóng
            </Button>
            <Button variant="solid" onClick={save} disabled={mark.isPending || roster.isPending}>
              Lưu điểm danh
            </Button>
          </>
        )
      }
    >
      {cancelled ? (
        <EmptyState
          title="Buổi học đã huỷ"
          description={session.cancellationReason ? `Lý do: ${session.cancellationReason}` : 'Buổi học này không diễn ra.'}
        />
      ) : (
        <div className="flex flex-col gap-5">
          <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
            <Field label="Nội dung buổi học">{(id) => <Input id={id} value={topic} onChange={(e) => setTopic(e.target.value)} />}</Field>
            <Field label="Phòng học">
              {(id) => <Input id={id} maxLength={200} value={location} onChange={(e) => setLocation(e.target.value)} />}
            </Field>
            <Field label="Ghi chú">{(id) => <Textarea id={id} rows={1} value={note} onChange={(e) => setNote(e.target.value)} />}</Field>
          </div>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-sm text-ink-muted">
              {unmarked > 0 ? `${unmarked} học viên chưa điểm danh` : 'Đã điểm danh đủ'} ·{' '}
              <Badge tone={SESSION_STATUS[session.sessionStatus].tone}>{SESSION_STATUS[session.sessionStatus].label}</Badge>
            </p>
            <Button variant="secondary" size="sm" onClick={markAllPresent}>
              <CheckCheck className="size-4" strokeWidth={1.5} /> Tất cả có mặt
            </Button>
          </div>
          {roster.isPending ? (
            <SkeletonRows rows={4} />
          ) : roster.data?.length === 0 ? (
            <EmptyState title="Lớp chưa có học viên" description="Thêm học viên vào lớp để điểm danh." />
          ) : (
            <ul className="divide-y divide-line rounded-md border border-line">
              {roster.data?.map((row) => (
                <li key={row.enrollmentId} className="flex flex-col gap-2 px-3 py-3 md:flex-row md:items-center md:justify-between">
                  <div className="flex items-center gap-3">
                    <Avatar name={row.displayName} size="sm" />
                    <div className="min-w-0">
                      <p className="text-sm font-medium text-ink">{row.displayName}</p>
                      <p className="text-xs text-ink-muted">
                        {[row.studentCode, !row.hasAccount && 'Không tài khoản'].filter(Boolean).join(' · ')}
                      </p>
                      {row.absenceRequest && (
                        <div className="mt-1.5 flex flex-wrap items-center gap-1.5 text-xs">
                          <Badge tone={ABSENCE_STATUS[row.absenceRequest.status].tone}>
                            <MessageSquareText className="size-3" strokeWidth={2} /> Xin nghỉ · {ABSENCE_STATUS[row.absenceRequest.status].label}
                          </Badge>
                          <span className="text-ink-muted">{row.absenceRequest.reason}</span>
                          {row.absenceRequest.status === 'PENDING' && (
                            <span className="flex gap-1">
                              <Button variant="soft" size="xs" onClick={() => review(row.absenceRequest, true)} disabled={reviewAbsence.isPending}>
                                <Check className="size-3.5" strokeWidth={2} /> Duyệt
                              </Button>
                              <Button variant="danger-ghost" size="xs" onClick={() => review(row.absenceRequest, false)} disabled={reviewAbsence.isPending}>
                                <X className="size-3.5" strokeWidth={2} /> Từ chối
                              </Button>
                            </span>
                          )}
                        </div>
                      )}
                    </div>
                  </div>
                  <div className="grid grid-cols-4 gap-1.5" role="radiogroup" aria-label={`Điểm danh ${row.displayName}`}>
                    {OPTIONS.map((option) => {
                      const active = statuses[row.enrollmentId] === option
                      return (
                        <button
                          key={option}
                          type="button"
                          role="radio"
                          aria-checked={active}
                          onClick={() => setEdits((prev) => ({ ...prev, [row.enrollmentId]: option }))}
                          className={`min-h-11 rounded-md border px-2 text-xs font-medium transition-colors md:min-h-8 md:px-3 ${
                            active ? ACTIVE_STYLE[option] : 'border-line text-ink-muted hover:bg-app'
                          }`}
                        >
                          {ATTENDANCE[option].short}
                        </button>
                      )
                    })}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </Modal>
  )
}
