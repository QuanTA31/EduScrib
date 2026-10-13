import { useState } from 'react'
import { toast } from 'sonner'
import { Check, MessageSquareText, X } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import { StatusBadge } from '../../../components/ui/Badge.jsx'
import { Card, CardHeader } from '../../../components/ui/Card.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { useAbsenceRequests, useReviewAbsence } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { ABSENCE_STATUS } from '../../../lib/labels.js'
import { dateTime } from '../../../lib/format.js'

/**
 * Students' absence requests. Approving a request for a session that has started marks "absent excused" right away;
 * for a future session it is only recorded and the teacher still takes attendance.
 */
export default function AbsenceRequestsCard({ limit }) {
  const [showClosed, setShowClosed] = useState(false)
  const requests = useAbsenceRequests(showClosed)
  const review = useReviewAbsence()
  const act = (r, approve) =>
    review.mutate(
      { id: r.id, approve, note: null },
      {
        onSuccess: () => toast.success(approve ? `Đã duyệt đơn của ${r.studentName}` : 'Đã từ chối đơn xin nghỉ'),
        onError: (e) => toast.error(errorMessage(e)),
      },
    )

  return (
    <Card>
      <CardHeader
        title="Đơn xin nghỉ"
        subtitle="Học viên gửi từ lịch học của mình"
        icon={MessageSquareText}
        actions={
          <Button variant="ghost" size="xs" onClick={() => setShowClosed((v) => !v)}>
            {showClosed ? 'Chỉ đơn chờ duyệt' : 'Xem cả đơn đã xử lý'}
          </Button>
        }
      />
      <QueryState query={requests}>
        {(list) => {
          const rows = limit ? list.slice(0, limit) : list
          if (!rows.length) {
            return (
              <EmptyState
                icon={MessageSquareText}
                title={showClosed ? 'Chưa có đơn xin nghỉ' : 'Không có đơn chờ duyệt'}
                description="Học viên có tài khoản gửi đơn xin nghỉ cho từng buổi học; đơn sẽ hiện ở đây."
              />
            )
          }
          return (
            <ul className="flex flex-col gap-2 px-4 pb-4 md:px-5">
              {rows.map((r) => (
                <li key={r.id} className="flex flex-col gap-2 rounded-2xl bg-[#f1f5f9] p-3.5 sm:flex-row sm:items-center sm:justify-between">
                  <div className="min-w-0 text-sm">
                    <p className="flex flex-wrap items-center gap-2 font-bold">
                      {r.studentName} <StatusBadge status={ABSENCE_STATUS[r.status]} />
                    </p>
                    <p className="text-xs text-ink-muted">
                      {r.className} · buổi {dateTime(r.sessionStartsAt)}
                    </p>
                    <p className="mt-1 text-ink">“{r.reason}”</p>
                    {r.reviewNote && <p className="mt-0.5 text-xs text-ink-muted">Ghi chú: {r.reviewNote}</p>}
                  </div>
                  {r.status === 'PENDING' && (
                    <div className="flex shrink-0 gap-2">
                      <Button variant="danger-ghost" size="xs" onClick={() => act(r, false)} disabled={review.isPending}>
                        <X className="size-3.5" strokeWidth={2} /> Từ chối
                      </Button>
                      <Button variant="solid" size="xs" onClick={() => act(r, true)} disabled={review.isPending}>
                        <Check className="size-3.5" strokeWidth={2} /> Duyệt
                      </Button>
                    </div>
                  )}
                </li>
              ))}
            </ul>
          )
        }}
      </QueryState>
    </Card>
  )
}
