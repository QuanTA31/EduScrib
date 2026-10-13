import { useState } from 'react'
import dayjs from 'dayjs'
import { toast } from 'sonner'
import { Check, CreditCard, QrCode, Zap } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge from '../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import DataTable from '../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Checkbox } from '../../components/ui/Field.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import { useBilling, useCancelPlanRequest, usePlanPayosCheckout, useRequestPlan } from '../../features/teacher/api.js'
import StorageAddonsCard from '../../features/teacher/components/StorageAddonsCard.jsx'
import UsagePanel from '../../features/teacher/components/UsagePanel.jsx'
import { errorMessage } from '../../lib/api.js'
import { PLAN_FEATURES, PLAN_LIMITS, PLAN_PAYMENT_METHOD } from '../../lib/labels.js'
import { date, dateTime, fileSize, money } from '../../lib/format.js'

const PAYMENT_STATUS = {
  PENDING: { label: 'Chờ xác nhận', tone: 'warning' },
  CONFIRMED: { label: 'Đã xác nhận', tone: 'success' },
  FAILED: { label: 'Không thành công', tone: 'neutral' },
  REFUNDED: { label: 'Đã hoàn tiền', tone: 'info' },
}
const CYCLE = { MONTHLY: 'tháng', YEARLY: 'năm' }

const parse = (json, fallback) => {
  try {
    return json ? JSON.parse(json) : fallback
  } catch {
    return fallback
  }
}

function PendingRequest({ request, account, payosEnabled }) {
  const cancel = useCancelPlanRequest()
  const checkout = usePlanPayosCheckout()
  const payWithPayos = () =>
    checkout.mutate(request.id, {
      onSuccess: (r) => window.location.assign(r.checkoutUrl),
      onError: (e) => toast.error(errorMessage(e)),
    })
  return (
    <Card className="border border-warning/40">
      <CardHeader title="Yêu cầu đang chờ thanh toán" subtitle={request.description} />
      {request.storageAddonLines?.length > 0 && (
        <ul className="flex flex-col gap-1 px-5 pb-3 text-sm text-ink-muted md:px-6">
          {request.storageAddonLines.map((line, i) => (
            <li key={i} className="flex justify-between gap-3">
              <span>
                {line.addonName} (+{fileSize(line.extraBytes)})
              </span>
              <span className="font-semibold text-ink tabular-nums">{money(line.amount)}</span>
            </li>
          ))}
        </ul>
      )}
      {payosEnabled && (
        <CardBody className="flex flex-col gap-2 border-b border-line sm:flex-row sm:items-center sm:justify-between">
          <div>
            <p className="text-2xl font-extrabold text-ink">{money(request.amount)}</p>
            <p className="text-xs text-ink-muted">Gói hoặc dung lượng mua thêm được kích hoạt tự động ngay khi thanh toán thành công.</p>
          </div>
          <Button variant="primary" onClick={payWithPayos} disabled={checkout.isPending} className="w-full sm:w-auto">
            <Zap className="size-4" strokeWidth={2} /> {checkout.isPending ? 'Đang mở PayOS…' : 'Thanh toán qua PayOS'}
          </Button>
        </CardBody>
      )}
      {payosEnabled && (
        <p className="px-5 pt-4 text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase md:px-6">Hoặc chuyển khoản thủ công</p>
      )}
      <CardBody className="grid grid-cols-1 gap-5 md:grid-cols-[auto_1fr]">
        {request.vietQrUrl ? (
          <img
            src={request.vietQrUrl}
            alt={`Mã VietQR chuyển ${money(request.amount)}`}
            className="mx-auto h-auto w-52 rounded-md border border-line"
          />
        ) : (
          <div className="mx-auto flex size-40 items-center justify-center rounded-md bg-app text-ink-muted">
            <QrCode className="size-10" strokeWidth={1.25} />
          </div>
        )}
        <div className="flex flex-col gap-2 text-sm">
          {account ? (
            <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1.5">
              <dt className="text-ink-muted">Ngân hàng</dt>
              <dd className="font-medium">{account.bankShortName}</dd>
              <dt className="text-ink-muted">Số tài khoản</dt>
              <dd className="font-mono font-medium">{account.accountNumber}</dd>
              <dt className="text-ink-muted">Chủ tài khoản</dt>
              <dd className="font-medium">{account.accountHolderName}</dd>
              <dt className="text-ink-muted">Số tiền</dt>
              <dd className="font-semibold text-primary">{money(request.amount)}</dd>
              <dt className="text-ink-muted">Nội dung</dt>
              <dd className="font-mono font-semibold">{request.transferReference}</dd>
            </dl>
          ) : (
            <p className="rounded-md bg-app p-3 text-ink-muted">
              EduScrib chưa cấu hình tài khoản nhận tiền. Vui lòng liên hệ quản trị viên qua mục Góp ý, ghi mã {request.transferReference}.
            </p>
          )}
          <p className="text-xs text-ink-muted">
            Kỳ sử dụng: {date(request.coveredPeriodStart)} – {date(request.coveredPeriodEnd)}. Quản trị viên xác nhận trong giờ làm việc;
            bạn sẽ nhận thông báo khi gói được kích hoạt.
          </p>
          <div>
            <Button
              variant="danger-ghost"
              size="sm"
              disabled={cancel.isPending}
              onClick={() =>
                window.confirm('Huỷ yêu cầu này?') && cancel.mutate(request.id, { onError: (e) => toast.error(errorMessage(e)) })
              }
            >
              Huỷ yêu cầu
            </Button>
          </div>
        </div>
      </CardBody>
    </Card>
  )
}

// Limit line of a plan card: storage shown as a size, other limits as counts
const limitText = (code, value) => {
  if (value == null) return 'không giới hạn'
  return code === 'MAX_STORAGE_BYTES' ? fileSize(value) : value.toLocaleString('vi-VN')
}

// One-cycle renewal price (from the BE) of the add-ons renewed with a paid plan. Mirrors the BE: the new period starts
// after the current one when renewing the same plan, and add-ons already paid past the new period end are not charged.
const addonsPrice = (addons, cycle, isCurrent, currentPeriodEnd) => {
  const now = dayjs()
  const start = isCurrent && currentPeriodEnd && dayjs(currentPeriodEnd).isAfter(now) ? dayjs(currentPeriodEnd) : now
  const end = start.add(1, cycle === 'YEARLY' ? 'year' : 'month')
  return addons
    .filter((a) => dayjs(a.periodEnd).isBefore(end))
    .reduce((sum, a) => sum + ((cycle === 'YEARLY' ? a.renewYearlyPrice : a.renewMonthlyPrice) ?? 0), 0)
}

function PlanOption({ plan, current, hasPending, activeAddons, includeAddons }) {
  const request = useRequestPlan()
  const limits = parse(plan.limitsJson, {})
  const features = parse(plan.featuresJson, [])
  const isCurrent = current.planCode === plan.planCode
  const isFree = plan.planCode === 'FREE'
  // Unlimited-storage plans (no MAX_STORAGE_BYTES value) renew no add-ons
  const addonMonthly = addonsPrice(activeAddons, 'MONTHLY', isCurrent, current.currentPeriodEnd)
  const addonYearly = addonsPrice(activeAddons, 'YEARLY', isCurrent, current.currentPeriodEnd)
  const order = (billingCycle) =>
    request.mutate(
      { planCode: plan.planCode, billingCycle, storageAddonIds: includeAddons ? null : [] },
      {
        onSuccess: () => toast.success('Đã tạo yêu cầu, hãy chuyển khoản theo thông tin phía trên'),
        onError: (e) => toast.error(errorMessage(e)),
      },
    )
  return (
    <div className={`flex h-full flex-col gap-4 surface rounded-2xl p-5  ${isCurrent ? 'ring-2 ring-primary' : ''}`}>
      <div className="flex items-start justify-between gap-2">
        <div>
          <p className="text-lg font-semibold">{plan.planName}</p>
          {plan.description && <p className="text-xs text-ink-muted">{plan.description}</p>}
        </div>
        {isCurrent && <Badge tone="primary">Đang dùng</Badge>}
      </div>
      <div>
        {isFree ? (
          <p className="text-2xl font-bold">0 đ</p>
        ) : plan.monthlyPrice != null ? (
          <p className="text-2xl font-bold">
            {money(plan.monthlyPrice)}
            <span className="text-sm font-normal text-ink-muted"> / tháng</span>
          </p>
        ) : (
          <p className="text-sm text-ink-muted">Chưa có giá</p>
        )}
        {plan.yearlyPrice != null && <p className="text-xs text-ink-muted">hoặc {money(plan.yearlyPrice)} / năm</p>}
      </div>
      <ul className="flex flex-1 flex-col gap-1.5 text-sm">
        {Object.entries(limits).map(([code, value]) => (
          <li key={code} className="flex items-start gap-2">
            <Check className="mt-0.5 size-4 shrink-0 text-primary" strokeWidth={2} />
            {PLAN_LIMITS[code] ?? code}: {limitText(code, value)}
          </li>
        ))}
        {features.map((code) => (
          <li key={code} className="flex items-start gap-2">
            <Check className="mt-0.5 size-4 shrink-0 text-primary" strokeWidth={2} />
            {PLAN_FEATURES[code] ?? code}
          </li>
        ))}
      </ul>
      {!isFree && includeAddons && limits.MAX_STORAGE_BYTES != null && (addonMonthly > 0 || addonYearly > 0) && (
        <p className="text-xs text-ink-muted">
          Kèm dung lượng mua thêm: +{money(addonMonthly)}/tháng hoặc +{money(addonYearly)}/năm
        </p>
      )}
      {!isFree && (
        <div className="flex flex-col gap-2">
          <Button
            variant={isCurrent ? 'solid' : 'secondary'}
            size="sm"
            disabled={hasPending || plan.monthlyPrice == null || request.isPending}
            onClick={() => order('MONTHLY')}
          >
            {isCurrent ? 'Gia hạn 1 tháng' : 'Chọn gói tháng'}
          </Button>
          {plan.yearlyPrice != null && (
            <Button variant="ghost" size="sm" disabled={hasPending || request.isPending} onClick={() => order('YEARLY')}>
              {isCurrent ? 'Gia hạn 1 năm' : 'Chọn gói năm'}
            </Button>
          )}
        </div>
      )}
    </div>
  )
}

export default function BillingPage() {
  const billing = useBilling()
  const [includeAddons, setIncludeAddons] = useState(true)
  return (
    <>
      <PageHeader
        icon={CreditCard}
        eyebrow="Gói dịch vụ EduScrib"
        title="Quản lý gói & thanh toán"
        description="Chọn gói rồi thanh toán qua PayOS (kích hoạt tự động) hoặc chuyển khoản VietQR (quản trị viên xác nhận). Gia hạn sớm không mất ngày còn lại."
      />
      <QueryState query={billing}>
        {(b) => {
          const pending = b.payments.find((p) => p.status === 'PENDING')
          const activeAddons = (b.storageAddons ?? []).filter((a) => a.status === 'ACTIVE')
          return (
            <div className="flex flex-col gap-5">
              <Reveal variant="app">
                <Card>
                  <CardBody className="flex flex-col gap-1 sm:flex-row sm:items-center sm:justify-between">
                    <div>
                      <p className="text-xs font-semibold uppercase tracking-wide text-ink-muted">Gói hiện tại</p>
                      <p className="text-xl font-bold text-primary">{b.currentPlan.planName}</p>
                    </div>
                    <p className="text-sm text-ink-muted">
                      {b.currentPlan.currentPeriodEnd ? `Hiệu lực đến ${date(b.currentPlan.currentPeriodEnd)}` : 'Không thời hạn'}
                      {b.currentPlan.lockedPriceAmount != null &&
                        ` · ${money(b.currentPlan.lockedPriceAmount)}/${CYCLE[b.currentPlan.billingCycle] ?? 'kỳ'} (giữ giá đến hết kỳ)`}
                    </p>
                  </CardBody>
                  {b.currentPlan.lapsedPlanName && (
                    <CardBody className="flex flex-col gap-2 border-t border-line sm:flex-row sm:items-center sm:justify-between">
                      <p className="text-sm text-warning">
                        Gói {b.currentPlan.lapsedPlanName} đã hết hạn ngày {date(b.currentPlan.lapsedAt)} — tài khoản đang dùng giới hạn gói{' '}
                        {b.currentPlan.planName}.
                      </p>
                      <Button
                        size="sm"
                        onClick={() => document.getElementById('plans')?.scrollIntoView({ behavior: 'smooth', block: 'start' })}
                      >
                        Gia hạn
                      </Button>
                    </CardBody>
                  )}
                </Card>
              </Reveal>
              <Reveal variant="app">
                <UsagePanel />
              </Reveal>
              {pending && (
                <Reveal variant="app">
                  <PendingRequest request={pending} account={b.billingAccount} payosEnabled={b.payosEnabled} />
                </Reveal>
              )}
              {activeAddons.length > 0 && (
                <Reveal variant="app">
                  <Checkbox
                    checked={includeAddons}
                    onChange={(e) => setIncludeAddons(e.target.checked)}
                    label="Gia hạn kèm dung lượng mua thêm"
                    description="Khi mua hoặc gia hạn gói trả phí, dung lượng mua thêm đang dùng được gia hạn đến hết kỳ gói mới."
                  />
                </Reveal>
              )}
              <RevealGroup id="plans" className="grid scroll-mt-20 grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-4">
                {b.plans.map((plan) => (
                  <RevealItem key={plan.planCode} variant="app">
                    <PlanOption
                      plan={plan}
                      current={b.currentPlan}
                      hasPending={!!pending}
                      activeAddons={activeAddons}
                      includeAddons={includeAddons}
                    />
                  </RevealItem>
                ))}
              </RevealGroup>
              <Reveal variant="app">
                <StorageAddonsCard offers={b.storageAddonOffers ?? []} addons={b.storageAddons ?? []} hasPending={!!pending} />
              </Reveal>
              <Reveal variant="app">
                <Card>
                  <CardHeader title="Lịch sử thanh toán" />
                  <DataTable
                    rows={b.payments}
                    mobileTitle={(p) => `${p.description} · ${money(p.amount)}`}
                    empty={<EmptyState icon={CreditCard} title="Chưa có thanh toán" />}
                    columns={[
                      { key: 'createdAt', header: 'Ngày yêu cầu', render: (p) => dateTime(p.createdAt) },
                      { key: 'plan', header: 'Gói', hideOnMobile: true, render: (p) => p.description },
                      { key: 'period', header: 'Kỳ', render: (p) => `${date(p.coveredPeriodStart)} – ${date(p.coveredPeriodEnd)}` },
                      { key: 'amount', header: 'Số tiền', className: 'text-right', render: (p) => money(p.amount) },
                      {
                        key: 'ref',
                        header: 'Nội dung CK',
                        render: (p) => <span className="font-mono text-xs">{p.transferReference}</span>,
                      },
                      {
                        key: 'status',
                        header: 'Trạng thái',
                        render: (p) => (
                          <span className="inline-flex flex-col items-start">
                            <Badge tone={PAYMENT_STATUS[p.status]?.tone}>{PAYMENT_STATUS[p.status]?.label}</Badge>
                            {p.status === 'CONFIRMED' && p.paymentMethod === 'PAYMENT_GATEWAY' && (
                              <span className="mt-0.5 text-xs text-ink-muted">{PLAN_PAYMENT_METHOD.PAYMENT_GATEWAY}</span>
                            )}
                            {p.adminNote && <span className="mt-0.5 text-xs text-ink-muted">{p.adminNote}</span>}
                          </span>
                        ),
                      },
                    ]}
                  />
                </Card>
              </Reveal>
            </div>
          )
        }}
      </QueryState>
    </>
  )
}
