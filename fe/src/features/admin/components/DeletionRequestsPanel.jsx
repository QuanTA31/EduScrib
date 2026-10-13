import { useState } from 'react'
import { toast } from 'sonner'
import { ShieldAlert } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import Modal from '../../../components/ui/Modal.jsx'
import { Card, CardBody } from '../../../components/ui/Card.jsx'
import { Checkbox, Field, Textarea } from '../../../components/ui/Field.jsx'
import DataTable from '../../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { useCompleteDeletion, useDeletionRequests, useRejectDeletion, useStartDeletion } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { ROLE } from '../../../lib/labels.js'
import { date, dateTime } from '../../../lib/format.js'

const DAY_MS = 86_400_000

const STATUS = {
  RECEIVED: { label: 'Mới', tone: 'warning' },
  IN_PROGRESS: { label: 'Đang xử lý', tone: 'info' },
  COMPLETED: { label: 'Đã xoá', tone: 'neutral' },
  REJECTED: { label: 'Từ chối / rút', tone: 'neutral' },
}
const fail = (e) => toast.error(errorMessage(e))

/** Asks the admin for the note sent to the user before rejecting or completing a request. */
function DecisionModal({ decision, onClose }) {
  const reject = useRejectDeletion()
  const complete = useCompleteDeletion()
  const [note, setNote] = useState('')
  const rejecting = decision.type === 'reject'
  const mutation = rejecting ? reject : complete
  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title={rejecting ? 'Từ chối yêu cầu xoá' : 'Xoá tài khoản theo yêu cầu'}
      subtitle={
        rejecting
          ? `Lý do được gửi cho ${decision.request.displayName ?? 'người dùng'} qua thông báo và email.`
          : 'Tài khoản bị khoá đăng nhập ngay (xoá mềm), khôi phục được ở tab "Không hoạt động" trong 30 ngày, sau đó dữ liệu cá nhân bị xoá hẳn.'
      }
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button
            variant={rejecting ? 'solid' : 'danger'}
            disabled={mutation.isPending || (rejecting && !note.trim())}
            onClick={() =>
              mutation.mutate(
                { id: decision.request.id, note: note.trim() || null },
                { onSuccess: () => (toast.success(rejecting ? 'Đã từ chối yêu cầu' : 'Đã xoá tài khoản'), onClose()), onError: fail },
              )
            }
          >
            {rejecting ? 'Từ chối' : 'Xoá tài khoản'}
          </Button>
        </>
      }
    >
      <Field label={rejecting ? 'Lý do từ chối' : 'Lời nhắn cho người dùng (tuỳ chọn)'} required={rejecting}>
        {(id) => <Textarea id={id} rows={3} maxLength={2000} value={note} onChange={(e) => setNote(e.target.value)} />}
      </Field>
    </Modal>
  )
}

/** Module Z: personal data deletion requests (Decree 13/2023), handled with the same soft delete → purge process. */
export default function DeletionRequestsPanel() {
  const [includeClosed, setIncludeClosed] = useState(false)
  const requests = useDeletionRequests(includeClosed)
  const start = useStartDeletion()
  const [decision, setDecision] = useState(null)
  const [now] = useState(() => Date.now())
  return (
    <Card>
      <CardBody className="border-b border-line py-3">
        <Checkbox label="Hiện cả yêu cầu đã xử lý" checked={includeClosed} onChange={(e) => setIncludeClosed(e.target.checked)} />
      </CardBody>
      <QueryState query={requests}>
        {(list) => (
          <DataTable
            rows={list}
            mobileTitle={(r) => r.displayName ?? r.login}
            empty={
              <EmptyState
                icon={ShieldAlert}
                title="Không có yêu cầu xoá dữ liệu"
                description="Người dùng gửi yêu cầu ở trang Cài đặt / Hồ sơ."
              />
            }
            columns={[
              {
                key: 'user',
                header: 'Tài khoản',
                hideOnMobile: true,
                render: (r) => (
                  <span className="flex flex-col">
                    <span className="font-medium">{r.displayName ?? '—'}</span>
                    <span className="text-xs text-ink-muted">{r.login}</span>
                  </span>
                ),
              },
              { key: 'role', header: 'Vai trò', render: (r) => ROLE[r.role] },
              { key: 'createdAt', header: 'Gửi lúc', render: (r) => dateTime(r.createdAt) },
              {
                key: 'dueAt',
                header: 'Hạn xử lý',
                render: (r) => {
                  if (!r.dueAt) return '—'
                  const left = Math.ceil((new Date(r.dueAt).getTime() - now) / DAY_MS)
                  return (
                    <span className="flex flex-col items-start gap-0.5">
                      <span>{date(r.dueAt)}</span>
                      <Badge tone={left <= 3 ? 'danger' : left <= 7 ? 'warning' : 'neutral'}>
                        {left >= 0 ? `còn ${left} ngày` : `quá ${-left} ngày`}
                      </Badge>
                    </span>
                  )
                },
              },
              { key: 'reason', header: 'Lý do', render: (r) => <span className="text-sm">{r.reason ?? '—'}</span> },
              {
                key: 'status',
                header: 'Trạng thái',
                render: (r) => (
                  <span className="flex flex-col items-start gap-0.5">
                    <Badge tone={STATUS[r.status].tone}>{STATUS[r.status].label}</Badge>
                    {r.adminNote && <span className="text-xs text-ink-muted">{r.adminNote}</span>}
                  </span>
                ),
              },
              {
                key: 'actions',
                header: '',
                className: 'text-right',
                render: (r) =>
                  (r.status === 'RECEIVED' || r.status === 'IN_PROGRESS') && (
                    <div className="flex flex-wrap justify-end gap-1">
                      {r.status === 'RECEIVED' && (
                        <Button variant="ghost" size="xs" onClick={() => start.mutate(r.id, { onError: fail })}>
                          Bắt đầu xử lý
                        </Button>
                      )}
                      <Button variant="ghost" size="xs" onClick={() => setDecision({ type: 'reject', request: r })}>
                        Từ chối
                      </Button>
                      <Button variant="danger-ghost" size="xs" onClick={() => setDecision({ type: 'complete', request: r })}>
                        Xoá tài khoản
                      </Button>
                    </div>
                  ),
              },
            ]}
          />
        )}
      </QueryState>
      {decision && <DecisionModal decision={decision} onClose={() => setDecision(null)} />}
    </Card>
  )
}
