import { useState } from 'react'
import { toast } from 'sonner'
import { ClipboardList, Images, Merge } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Tabs from '../../components/ui/Tabs.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../components/ui/Badge.jsx'
import { Card } from '../../components/ui/Card.jsx'
import { Checkbox, Field, Select, Textarea } from '../../components/ui/Field.jsx'
import Modal from '../../components/ui/Modal.jsx'
import DataTable from '../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useAdminFeedback, useMarkDuplicate, useReplyFeedback, useUpdateFeedback } from '../../features/admin/api.js'
import FeedbackStatsCards from '../../features/admin/components/FeedbackStatsCards.jsx'
import { downloadFile } from '../../lib/download.js'
import { errorMessage } from '../../lib/api.js'
import { FEEDBACK_STATUS, FEEDBACK_TYPE, ROLE } from '../../lib/labels.js'
import { dateTime } from '../../lib/format.js'

function FeedbackModal({ feedback, candidates, onClose }) {
  const [reply, setReply] = useState('')
  const [status, setStatus] = useState(feedback?.status)
  const [note, setNote] = useState(feedback?.adminNote ?? '')
  const [originalId, setOriginalId] = useState('')
  const replyMutation = useReplyFeedback()
  const update = useUpdateFeedback()
  const duplicate = useMarkDuplicate()
  const fail = (e) => toast.error(errorMessage(e))
  if (!feedback) return <Modal open={false} onClose={onClose} title="" />
  return (
    <Modal
      open
      onClose={onClose}
      size="lg"
      title={feedback.title}
      subtitle={`${feedback.submitterName} (${ROLE[feedback.submitterRole]}) · ${dateTime(feedback.createdAt)}`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Đóng
          </Button>
          <Button
            variant="solid"
            onClick={() =>
              update.mutate(
                { id: feedback.id, status, adminNote: note || null },
                { onSuccess: () => (toast.success('Đã cập nhật'), onClose()), onError: (e) => toast.error(errorMessage(e)) },
              )
            }
          >
            Lưu trạng thái
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        <div className="flex flex-wrap gap-2">
          <Badge>{FEEDBACK_TYPE[feedback.feedbackType]}</Badge>
          {feedback.pageUrl && <Badge tone="info">Trang: {feedback.pageUrl}</Badge>}
          {feedback.duplicateOfId && <Badge tone="warning">Đã gộp vào góp ý #{feedback.duplicateOfId}</Badge>}
          {feedback.duplicateCount > 0 && <Badge tone="primary">{feedback.duplicateCount} góp ý trùng đã gộp vào đây</Badge>}
        </div>
        {feedback.screenshotIds?.length > 0 && (
          <div className="flex flex-wrap gap-2">
            {feedback.screenshotIds.map((fileId, i) => (
              <Button
                key={fileId}
                variant="soft"
                size="xs"
                onClick={() =>
                  downloadFile(`/admin/feedback/${feedback.id}/screenshots/${fileId}`, { open: true }).catch((e) => toast.error(e.message))
                }
              >
                <Images className="size-3.5" strokeWidth={1.75} /> Ảnh chụp {i + 1}
              </Button>
            ))}
          </div>
        )}
        <p className="rounded-md bg-app/70 px-3 py-2 text-sm whitespace-pre-line">{feedback.content}</p>
        {feedback.replies.map((r) => (
          <div key={r.id} className="rounded-md border-l-4 border-primary bg-primary-soft/60 px-3 py-2 text-sm">
            <p className="text-xs font-semibold text-primary">
              {r.fromAdmin ? 'Quản trị viên' : feedback.submitterName} · {dateTime(r.createdAt)}
            </p>
            <p className="mt-0.5">{r.content}</p>
          </div>
        ))}
        <Field label="Trả lời người gửi" hint="Người gửi nhận thông báo trong app">
          {(id) => <Textarea id={id} rows={3} value={reply} onChange={(e) => setReply(e.target.value)} />}
        </Field>
        <Button
          variant="secondary"
          size="sm"
          className="self-start"
          disabled={!reply.trim() || replyMutation.isPending}
          onClick={() =>
            replyMutation.mutate({ id: feedback.id, content: reply }, { onSuccess: () => (toast.success('Đã gửi trả lời'), setReply('')) })
          }
        >
          Gửi trả lời
        </Button>
        <div className="grid grid-cols-1 gap-3 border-t border-line pt-4 md:grid-cols-2">
          <Field label="Trạng thái">
            {(id) => (
              <Select id={id} value={status} onChange={(e) => setStatus(e.target.value)}>
                {Object.entries(FEEDBACK_STATUS).map(([value, { label }]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          <Field label="Ghi chú nội bộ" hint="Người gửi không thấy ghi chú này">
            {(id) => <Textarea id={id} rows={1} value={note} onChange={(e) => setNote(e.target.value)} />}
          </Field>
        </div>
        {feedback.duplicateCount === 0 && (
          <div className="flex flex-col gap-2 border-t border-line pt-4">
            {feedback.duplicateOfId ? (
              <Button
                variant="secondary"
                size="sm"
                className="self-start"
                disabled={duplicate.isPending}
                onClick={() =>
                  duplicate.mutate({ id: feedback.id }, { onSuccess: () => (toast.success('Đã bỏ gộp'), onClose()), onError: fail })
                }
              >
                Bỏ gộp
              </Button>
            ) : (
              <div className="flex flex-col gap-2 sm:flex-row sm:items-end">
                <Field
                  label="Gộp vào góp ý trùng"
                  hint="Góp ý này sẽ theo trạng thái của góp ý gốc và ẩn khỏi danh sách"
                  className="flex-1"
                >
                  {(id) => (
                    <Select id={id} value={originalId} onChange={(e) => setOriginalId(e.target.value)}>
                      <option value="">— Chọn góp ý gốc —</option>
                      {candidates
                        .filter((c) => c.id !== feedback.id)
                        .map((c) => (
                          <option key={c.id} value={c.id}>
                            #{c.id} · {c.title}
                          </option>
                        ))}
                    </Select>
                  )}
                </Field>
                <Button
                  variant="secondary"
                  disabled={!originalId || duplicate.isPending}
                  onClick={() =>
                    duplicate.mutate(
                      { id: feedback.id, originalId: Number(originalId) },
                      { onSuccess: () => (toast.success('Đã gộp góp ý'), onClose()), onError: fail },
                    )
                  }
                >
                  <Merge className="size-4" strokeWidth={1.5} /> Gộp
                </Button>
              </div>
            )}
          </div>
        )}
      </div>
    </Modal>
  )
}

export default function AdminFeedbackPage() {
  const [status, setStatus] = useState('')
  const [includeDuplicates, setIncludeDuplicates] = useState(false)
  const feedback = useAdminFeedback({ status: status || undefined, includeDuplicates })
  const originals = useAdminFeedback({})
  const [selected, setSelected] = useState(null)
  return (
    <>
      <PageHeader
        icon={ClipboardList}
        eyebrow="Quản trị hệ thống"
        title="Trung tâm góp ý & phản hồi"
        description="Phản hồi từ giáo viên và học viên đã đăng nhập."
      />
      <FeedbackStatsCards />
      <Tabs
        className="mb-5"
        value={status}
        onChange={setStatus}
        tabs={[{ value: '', label: 'Tất cả' }, ...Object.entries(FEEDBACK_STATUS).map(([value, { label }]) => ({ value, label }))]}
      />
      <Reveal variant="app">
        <Card>
          <div className="border-b border-line px-5 py-3">
            <Checkbox
              label="Hiện cả góp ý đã gộp vào góp ý khác"
              checked={includeDuplicates}
              onChange={(e) => setIncludeDuplicates(e.target.checked)}
            />
          </div>
          <QueryState query={feedback}>
            {(list) => (
              <DataTable
                rows={list}
                onRowClick={setSelected}
                mobileTitle={(f) => f.title}
                empty={<EmptyState title="Không có góp ý" />}
                columns={[
                  {
                    key: 'title',
                    header: 'Tiêu đề',
                    hideOnMobile: true,
                    render: (f) => (
                      <span className="flex flex-col">
                        <span className="font-medium">{f.title}</span>
                        <span className="text-xs text-ink-muted">
                          #{f.id}
                          {f.duplicateCount > 0 && ` · ${f.duplicateCount} trùng`}
                          {f.duplicateOfId && ` · gộp vào #${f.duplicateOfId}`}
                          {f.screenshotIds?.length > 0 && ` · ${f.screenshotIds.length} ảnh`}
                        </span>
                      </span>
                    ),
                  },
                  { key: 'type', header: 'Loại', render: (f) => FEEDBACK_TYPE[f.feedbackType] },
                  { key: 'submitter', header: 'Người gửi', render: (f) => `${f.submitterName} (${ROLE[f.submitterRole]})` },
                  { key: 'createdAt', header: 'Gửi lúc', render: (f) => dateTime(f.createdAt) },
                  { key: 'replies', header: 'Trả lời', render: (f) => f.replies.length },
                  { key: 'status', header: 'Trạng thái', render: (f) => <StatusBadge status={FEEDBACK_STATUS[f.status]} /> },
                ]}
              />
            )}
          </QueryState>
        </Card>
      </Reveal>
      <FeedbackModal key={selected?.id} feedback={selected} candidates={originals.data ?? []} onClose={() => setSelected(null)} />
    </>
  )
}
