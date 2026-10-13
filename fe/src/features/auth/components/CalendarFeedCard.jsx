import { useState } from 'react'
import { toast } from 'sonner'
import { CalendarPlus, Copy, RefreshCw } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Input } from '../../../components/ui/Field.jsx'
import { useCalendarFeed, useRevokeCalendarFeed, useRotateCalendarFeed } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { date } from '../../../lib/format.js'

/**
 * Secret iCal link: Google Calendar ("Thêm lịch → Từ URL"), Apple Calendar or Outlook subscribe to it.
 * The link is shown once when created; creating a new one disables the old link.
 */
export default function CalendarFeedCard({ description }) {
  const feed = useCalendarFeed()
  const rotate = useRotateCalendarFeed()
  const revoke = useRevokeCalendarFeed()
  const [url, setUrl] = useState(null)

  const create = () =>
    rotate.mutate(null, {
      onSuccess: (r) => setUrl(r.url),
      onError: (e) => toast.error(errorMessage(e)),
    })

  return (
    <Card>
      <CardHeader title="Đồng bộ lịch (Google Calendar, iPhone)" subtitle={description} />
      <CardBody className="flex flex-col gap-3 text-sm">
        {url ? (
          <>
            <p className="text-ink-muted">Sao chép liên kết và dán vào Google Calendar → Thêm lịch → Từ URL. Liên kết chỉ hiện một lần.</p>
            <div className="flex gap-2">
              <Input readOnly value={url} onFocus={(e) => e.target.select()} aria-label="Liên kết lịch" />
              <Button
                variant="secondary"
                size="icon"
                aria-label="Sao chép liên kết"
                onClick={() => navigator.clipboard?.writeText(url).then(() => toast.success('Đã sao chép liên kết lịch'))}
              >
                <Copy className="size-4" strokeWidth={1.5} />
              </Button>
            </div>
          </>
        ) : feed.data?.active ? (
          <p className="text-ink-muted">
            Đang bật từ {date(feed.data.createdAt)}. Vì lý do bảo mật liên kết không hiện lại; tạo liên kết mới nếu cần dán lại (liên kết cũ
            sẽ ngừng hoạt động).
          </p>
        ) : (
          <p className="text-ink-muted">Chưa bật. Lịch trên điện thoại sẽ tự cập nhật khi thêm, đổi hoặc huỷ buổi học.</p>
        )}
        <div className="flex flex-col gap-2 sm:flex-row">
          <Button variant={feed.data?.active ? 'secondary' : 'solid'} size="sm" onClick={create} disabled={rotate.isPending}>
            {feed.data?.active ? <RefreshCw className="size-4" strokeWidth={1.5} /> : <CalendarPlus className="size-4" strokeWidth={1.5} />}
            {feed.data?.active ? 'Tạo liên kết mới' : 'Bật đồng bộ lịch'}
          </Button>
          {feed.data?.active && (
            <Button
              variant="danger-ghost"
              size="sm"
              onClick={() =>
                window.confirm('Tắt đồng bộ? Lịch đã thêm sẽ ngừng cập nhật.') && revoke.mutate(null, { onSuccess: () => setUrl(null) })
              }
            >
              Tắt đồng bộ
            </Button>
          )}
        </div>
      </CardBody>
    </Card>
  )
}
