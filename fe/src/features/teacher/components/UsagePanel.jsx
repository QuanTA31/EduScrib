import { AlertTriangle, Gauge } from 'lucide-react'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { QueryState, Skeleton } from '../../../components/ui/Feedback.jsx'
import UsageMeter from '../../../components/ui/UsageMeter.jsx'
import { useUsage } from '../api.js'
import { fileSize } from '../../../lib/format.js'

const ratio = (used, limit) => (limit == null ? null : limit === 0 ? (used > 0 ? 2 : 1) : used / limit)
const count = (value) => value.toLocaleString('vi-VN')

// Warning lines under the meters: over limit (data kept) > full (blocked) > storage nearly full
function warnings(u) {
  const metrics = [
    ['học viên đang học', u.students, 'thêm học viên'],
    ['lớp đang mở', u.classes, 'mở lớp mới'],
    ['dung lượng', { full: u.storage.full, overLimit: u.storage.overLimit }, 'tải thêm tệp'],
  ]
  if (u.overLimit) {
    const items = metrics.filter(([, m]) => m.overLimit).map(([label]) => label)
    return {
      tone: 'danger',
      text: `Vượt giới hạn ${items.join(', ')}. Dữ liệu vẫn được giữ nguyên; bạn chỉ chưa thêm mới được cho tới khi giảm bớt hoặc nâng gói.`,
    }
  }
  const full = metrics.filter(([, m]) => m.full).map(([, , action]) => action)
  if (full.length) return { tone: 'danger', text: `Đã đầy — không thể ${full.join(' / ')}.` }
  if (u.storage.nearLimit) return { tone: 'warning', text: 'Sắp hết dung lượng — xoá bớt tệp hoặc mua thêm dung lượng.' }
  return null
}

/** "Mức sử dụng" card: active students, open classes and storage against the current plan (+ storage add-ons). */
export default function UsagePanel() {
  const usage = useUsage()
  return (
    <Card>
      <CardHeader icon={Gauge} title="Mức sử dụng" subtitle={usage.data ? `Theo giới hạn gói ${usage.data.planName}` : undefined} />
      <QueryState
        query={usage}
        skeleton={
          <CardBody className="grid grid-cols-1 gap-5 md:grid-cols-3">
            {[0, 1, 2].map((i) => (
              <Skeleton key={i} className="h-16" />
            ))}
          </CardBody>
        }
      >
        {(u) => {
          const s = u.storage
          const warning = warnings(u)
          return (
            <CardBody className="flex flex-col gap-5">
              <div className="grid grid-cols-1 gap-5 md:grid-cols-3">
                <UsageMeter
                  label="Học viên đang học"
                  usedText={count(u.students.used)}
                  limitText={u.students.limit == null ? null : count(u.students.limit)}
                  ratio={ratio(u.students.used, u.students.limit)}
                />
                <UsageMeter
                  label="Lớp đang mở"
                  usedText={count(u.classes.used)}
                  limitText={u.classes.limit == null ? null : count(u.classes.limit)}
                  ratio={ratio(u.classes.used, u.classes.limit)}
                />
                <UsageMeter
                  label="Dung lượng lưu trữ"
                  usedText={fileSize(s.usedBytes)}
                  limitText={s.limitBytes == null ? null : fileSize(s.limitBytes)}
                  ratio={ratio(s.usedBytes, s.limitBytes)}
                  hint={
                    s.planLimitBytes == null
                      ? null
                      : `Gói ${u.planName}: ${fileSize(s.planLimitBytes)}${s.addonBytes > 0 ? ` + mua thêm: ${fileSize(s.addonBytes)}` : ''}`
                  }
                />
              </div>
              <dl className="grid grid-cols-1 gap-x-6 gap-y-1.5 border-t border-line pt-4 text-sm sm:grid-cols-3">
                {[
                  ['Tài liệu', s.materialBytes],
                  ['Mẫu báo cáo Excel', s.reportTemplateBytes],
                  ['Ảnh trang giới thiệu', s.pageImageBytes],
                ].map(([label, bytes]) => (
                  <div key={label} className="flex justify-between gap-3">
                    <dt className="text-ink-muted">{label}</dt>
                    <dd className="font-semibold text-ink tabular-nums">{fileSize(bytes)}</dd>
                  </div>
                ))}
              </dl>
              {warning && (
                <p className={`flex items-start gap-2 text-sm ${warning.tone === 'danger' ? 'text-danger' : 'text-warning'}`}>
                  <AlertTriangle className="mt-0.5 size-4 shrink-0" strokeWidth={2} aria-hidden="true" />
                  {warning.text}
                </p>
              )}
            </CardBody>
          )
        }}
      </QueryState>
    </Card>
  )
}
