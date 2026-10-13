import { AlertTriangle } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import { useUsage } from '../api.js'
import { fileSize } from '../../../lib/format.js'

const count = (value) => value.toLocaleString('vi-VN')

/**
 * Warning shown above every teacher page while the account is over a plan limit (e.g. after the paid plan expired):
 * data is kept, only adding new students / classes / files is blocked. Renders nothing while loading, on error or
 * when within the limits.
 */
export default function PlanLimitBanner() {
  const usage = useUsage()
  const u = usage.data
  if (!u?.overLimit) return null
  const items = [
    u.students.overLimit && `${count(u.students.used)}/${count(u.students.limit)} học viên đang học`,
    u.classes.overLimit && `${count(u.classes.used)}/${count(u.classes.limit)} lớp đang mở`,
    u.storage.overLimit && `${fileSize(u.storage.usedBytes)}/${fileSize(u.storage.limitBytes)} dung lượng`,
  ].filter(Boolean)
  return (
    <div className="mx-auto mb-4 max-w-7xl">
      <div
        role="status"
        className="surface flex flex-col gap-3 rounded-2xl border-l-4 border-l-warning p-4 sm:flex-row sm:items-center sm:justify-between md:px-5"
      >
        <div className="flex items-start gap-3">
          <AlertTriangle className="mt-0.5 size-5 shrink-0 text-warning" strokeWidth={2} aria-hidden="true" />
          <p className="text-sm text-ink">
            Tài khoản đang vượt giới hạn gói {u.planName}: <span className="font-semibold">{items.join(' · ')}</span>. Dữ liệu vẫn được giữ
            nguyên; bạn chỉ chưa thêm mới được cho tới khi giảm bớt hoặc nâng gói.
          </p>
        </div>
        <Button to="/app/billing" variant="soft" size="md" className="w-full shrink-0 sm:w-auto">
          Xem gói
        </Button>
      </div>
    </div>
  )
}
