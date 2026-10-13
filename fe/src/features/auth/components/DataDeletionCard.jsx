import { useState } from 'react'
import { toast } from 'sonner'
import { UserX } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import Modal from '../../../components/ui/Modal.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Field, Textarea } from '../../../components/ui/Field.jsx'
import { QueryState } from '../../../components/ui/Feedback.jsx'
import { useCancelDeletion, useMyDeletionRequests, useRequestDeletion } from '../deletionApi.js'
import { errorMessage } from '../../../lib/api.js'
import { date, dateTime } from '../../../lib/format.js'

const STATUS = {
  RECEIVED: { label: 'Đã gửi, chờ xử lý', tone: 'warning' },
  IN_PROGRESS: { label: 'Đang xử lý', tone: 'info' },
  COMPLETED: { label: 'Đã xoá', tone: 'neutral' },
  REJECTED: { label: 'Không thực hiện', tone: 'neutral' },
}

/**
 * Decree 13/2023: the user asks the admin to delete their account and personal data. `consequence` explains what is
 * deleted for this role (a teacher's classes, a student's profile…).
 */
export default function DataDeletionCard({ consequence }) {
  const requests = useMyDeletionRequests()
  const submit = useRequestDeletion()
  const cancel = useCancelDeletion()
  const [asking, setAsking] = useState(false)
  const [reason, setReason] = useState('')
  const fail = (e) => toast.error(errorMessage(e))
  return (
    <Card>
      <CardHeader icon={UserX} title="Xoá tài khoản & dữ liệu cá nhân" subtitle="Theo Nghị định 13/2023 về bảo vệ dữ liệu cá nhân" />
      <QueryState query={requests}>
        {(list) => {
          const open = list.find((r) => r.status === 'RECEIVED' || r.status === 'IN_PROGRESS')
          const last = list[0]
          return (
            <CardBody className="flex flex-col gap-3 text-sm">
              <p className="text-ink-muted">{consequence}</p>
              {last && (
                <div className="rounded-2xl bg-[#f1f5f9] px-4 py-3">
                  <div className="flex flex-wrap items-center gap-2">
                    <Badge tone={STATUS[last.status].tone}>{STATUS[last.status].label}</Badge>
                    <span className="text-xs text-ink-muted">Gửi lúc {dateTime(last.createdAt)}</span>
                  </div>
                  {last.dueAt && <p className="mt-1.5 text-xs text-ink-muted">Hạn phản hồi: {date(last.dueAt)}</p>}
                  {last.adminNote && <p className="mt-1.5 text-ink">{last.adminNote}</p>}
                </div>
              )}
              {open ? (
                open.status === 'RECEIVED' && (
                  <Button
                    variant="secondary"
                    size="sm"
                    className="self-start"
                    disabled={cancel.isPending}
                    onClick={() => cancel.mutate(open.id, { onSuccess: () => toast.success('Đã rút yêu cầu'), onError: fail })}
                  >
                    Rút yêu cầu
                  </Button>
                )
              ) : (
                <Button variant="danger-ghost" size="sm" className="self-start" onClick={() => setAsking(true)}>
                  Yêu cầu xoá tài khoản
                </Button>
              )}
            </CardBody>
          )
        }}
      </QueryState>
      {asking && (
        <Modal
          open
          onClose={() => setAsking(false)}
          size="sm"
          title="Yêu cầu xoá tài khoản"
          subtitle="Quản trị viên sẽ xem xét và báo kết quả qua thông báo/email. Sau khi xoá, bạn có 30 ngày để liên hệ khôi phục; sau đó dữ liệu cá nhân bị xoá hẳn."
          footer={
            <>
              <Button variant="secondary" onClick={() => setAsking(false)}>
                Huỷ
              </Button>
              <Button
                variant="danger"
                disabled={submit.isPending}
                onClick={() =>
                  submit.mutate(reason.trim() || null, {
                    onSuccess: () => (toast.success('Đã gửi yêu cầu xoá tài khoản'), setAsking(false), setReason('')),
                    onError: fail,
                  })
                }
              >
                Gửi yêu cầu
              </Button>
            </>
          }
        >
          <Field label="Lý do (tuỳ chọn)">
            {(id) => <Textarea id={id} rows={3} maxLength={2000} value={reason} onChange={(e) => setReason(e.target.value)} />}
          </Field>
        </Modal>
      )}
    </Card>
  )
}
