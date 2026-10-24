import { Link } from 'react-router'
import { Gem, KeyRound } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import { useSubscription } from '../../../features/teacher/api.js'
import DataDeletionCard from '../../../features/auth/components/DataDeletionCard.jsx'
import { PLAN_LIMITS } from '../../../lib/labels.js'
import { date, money } from '../../../lib/format.js'

/** Current plan with usage bars against the plan limits. */
function PlanCard() {
  const plan = useSubscription()
  const usageKey = {
    MAX_ACTIVE_STUDENTS: 'active_student_count',
    MAX_OPEN_CLASSES: 'open_class_count',
    MAX_RECEIPTS_PER_MONTH: 'receipts_this_month',
    MAX_REPORT_TEMPLATES: 'report_template_count',
  }
  return (
    <Card>
      <CardHeader icon={Gem} title="Gói đang dùng" />
      <QueryState query={plan}>
        {(p) => (
          <CardBody className="flex flex-col gap-4">
            <div>
              <p className="text-2xl font-bold text-primary">{p.planName}</p>
              <p className="text-sm text-ink-muted">
                {p.lockedPriceAmount != null
                  ? `${money(p.lockedPriceAmount)} / ${p.billingCycle === 'YEARLY' ? 'năm' : 'tháng'}`
                  : 'Chưa có giá'}
                {p.currentPeriodEnd ? ` · đến ${date(p.currentPeriodEnd)}` : ''}
              </p>
              {p.lapsedPlanName && (
                <p className="mt-1 text-xs text-warning">
                  Gói {p.lapsedPlanName} đã hết hạn ngày {date(p.lapsedAt)} ·{' '}
                  <Link to="/app/billing" className="font-semibold underline">
                    Gia hạn
                  </Link>
                </p>
              )}
            </div>
            {Object.entries(p.limits)
              .filter(([code]) => usageKey[code])
              .map(([code, limit]) => {
                const used = Number(p.usage[usageKey[code]] ?? 0)
                const percent = limit ? Math.round((used / limit) * 100) : 0
                return (
                  <div key={code}>
                    <div className="flex justify-between text-sm">
                      <span className="text-ink-muted">{PLAN_LIMITS[code]}</span>
                      <span className="font-medium">
                        {used} / {limit ?? 'Không giới hạn'}
                      </span>
                    </div>
                    {limit != null && (
                      <div className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-app">
                        <div
                          className={`h-full rounded-full ${percent > 85 ? 'bg-danger' : 'bg-primary'}`}
                          style={{ width: `${Math.min(100, percent)}%` }}
                        />
                      </div>
                    )}
                  </div>
                )
              })}
            <p className="text-xs text-ink-muted">
              Khi giá gói thay đổi, bạn được báo trước ít nhất 1 tháng và giữ giá cũ đến hết kỳ đã thanh toán.
            </p>
            <Button to="/app/billing">Nâng cấp / gia hạn gói</Button>
          </CardBody>
        )}
      </QueryState>
    </Card>
  )
}

/** Password card linking to the change-password screen. */
function PasswordCard() {
  return (
    <Card>
      <CardHeader icon={KeyRound} title="Mật khẩu" subtitle="Đổi mật khẩu đăng nhập của bạn" />
      <CardBody>
        <Button variant="secondary" size="sm" to="/change-password">
          Đổi mật khẩu
        </Button>
      </CardBody>
    </Card>
  )
}

// Settings tab: plan & usage, password, account deletion request.
export default function AccountSettingsPage() {
  return (
    <div className="flex max-w-4xl flex-col gap-6">
      <Reveal variant="app">
        <PlanCard />
      </Reveal>
      <Reveal variant="app">
        <PasswordCard />
      </Reveal>
      <Reveal variant="app">
        <DataDeletionCard consequence="Khi xoá, bạn không đăng nhập được nữa; sau 30 ngày, thông tin đăng nhập, liên hệ và trang giới thiệu của bạn bị xoá hẳn. Hãy xuất dữ liệu (Excel học viên, học phí, bảng điểm) trước khi gửi yêu cầu." />
      </Reveal>
    </div>
  )
}
