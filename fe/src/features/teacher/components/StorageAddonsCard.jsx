import { toast } from 'sonner'
import { HardDrive } from 'lucide-react'
import Badge, { StatusBadge } from '../../../components/ui/Badge.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { EmptyState } from '../../../components/ui/Feedback.jsx'
import { RevealGroup, RevealItem } from '../../../components/ui/Reveal.jsx'
import { useRenewStorageAddon, useRequestStorageAddon } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { STORAGE_ADDON_STATUS } from '../../../lib/labels.js'
import { date, fileSize, money } from '../../../lib/format.js'

const GIB = 1024 * 1024 * 1024
const CYCLE = { MONTHLY: 'tháng', YEARLY: 'năm' }
const created = () => toast.success('Đã tạo yêu cầu, hãy thanh toán theo thông tin phía trên')

/** One add-on the teacher owns: size, period, status and (Free plan only) own-cycle renewal buttons. */
function OwnedAddon({ addon, hasPending }) {
  const renew = useRenewStorageAddon()
  const order = (billingCycle) =>
    renew.mutate({ id: addon.id, billingCycle }, { onSuccess: created, onError: (e) => toast.error(errorMessage(e)) })
  const canRenewAlone = addon.status === 'ACTIVE' && !addon.renewsWithPlan
  return (
    <li className="flex flex-col gap-3 py-3 sm:flex-row sm:items-center sm:justify-between">
      <div className="min-w-0">
        <p className="flex flex-wrap items-center gap-2 font-semibold text-ink">
          {addon.addonName}
          <StatusBadge status={STORAGE_ADDON_STATUS[addon.status]} />
          {addon.status === 'ACTIVE' && addon.renewsWithPlan && <Badge tone="primary">Gia hạn cùng gói</Badge>}
        </p>
        <p className="text-xs text-ink-muted">
          +{fileSize(addon.extraBytes)} · {date(addon.periodStart)} – {date(addon.periodEnd)} · {money(addon.lockedPriceAmount)}/
          {CYCLE[addon.billingCycle]}
        </p>
      </div>
      {canRenewAlone && (
        <div className="flex flex-col gap-2 sm:flex-row">
          <Button
            variant="secondary"
            size="sm"
            className="w-full sm:w-auto"
            disabled={hasPending || renew.isPending}
            onClick={() => order('MONTHLY')}
          >
            Gia hạn tháng
          </Button>
          <Button
            variant="ghost"
            size="sm"
            className="w-full sm:w-auto"
            disabled={hasPending || renew.isPending}
            onClick={() => order('YEARLY')}
          >
            Gia hạn năm
          </Button>
        </div>
      )}
    </li>
  )
}

/** One add-on on sale: prorated price until the plan period end on a paid plan, monthly/yearly choice on Free. */
function AddonOffer({ offer, hasPending }) {
  const request = useRequestStorageAddon()
  const order = (billingCycle) =>
    request.mutate({ addonCode: offer.addonCode, billingCycle }, { onSuccess: created, onError: (e) => toast.error(errorMessage(e)) })
  const paidPlan = offer.planPeriodEnd != null
  const busy = hasPending || request.isPending
  return (
    <div className="flex h-full flex-col gap-3 rounded-2xl border border-line p-4">
      <div>
        <p className="font-semibold text-ink">{offer.addonName}</p>
        <p className="text-sm text-ink-muted">
          +{fileSize(offer.extraBytes)} · {money(offer.monthlyPrice)}/tháng hoặc {money(offer.yearlyPrice)}/năm
        </p>
        <p className="text-xs text-ink-muted">≈ {money(Math.round(offer.monthlyPrice / (offer.extraBytes / GIB)))} / GB / tháng</p>
      </div>
      {paidPlan ? (
        <div className="mt-auto flex flex-col gap-1">
          <Button
            variant="solid"
            size="sm"
            className="w-full sm:w-auto sm:self-start"
            disabled={busy || offer.priceUntilPlanEnd == null}
            onClick={() => order(null)}
          >
            {offer.priceUntilPlanEnd == null ? 'Mua thêm' : `Mua · ${money(offer.priceUntilPlanEnd)} đến ${date(offer.planPeriodEnd)}`}
          </Button>
          <p className="text-xs text-ink-muted">
            {offer.priceUntilPlanEnd == null
              ? 'Gói sắp hết hạn — gia hạn gói trước.'
              : 'Giá tính theo số ngày còn lại của gói; sau đó gia hạn cùng gói.'}
          </p>
        </div>
      ) : (
        <div className="mt-auto flex flex-col gap-2 sm:flex-row">
          <Button variant="solid" size="sm" className="w-full sm:w-auto" disabled={busy} onClick={() => order('MONTHLY')}>
            Theo tháng {money(offer.monthlyPrice)}
          </Button>
          <Button variant="secondary" size="sm" className="w-full sm:w-auto" disabled={busy} onClick={() => order('YEARLY')}>
            Theo năm {money(offer.yearlyPrice)}
          </Button>
        </div>
      )}
    </div>
  )
}

/** "Dung lượng mua thêm" card on /app/billing: the teacher's add-ons and the add-ons on sale. */
export default function StorageAddonsCard({ offers, addons, hasPending }) {
  const empty = offers.length === 0 && addons.length === 0
  return (
    <Card>
      <CardHeader
        icon={HardDrive}
        title="Dung lượng mua thêm"
        subtitle="Dùng kèm bất kỳ gói nào; với gói trả phí, dung lượng mua thêm gia hạn cùng kỳ gói."
      />
      {empty ? (
        <EmptyState
          icon={HardDrive}
          title="Chưa có gói dung lượng mua thêm"
          description="Khi cần thêm chỗ lưu trữ, hãy xoá bớt tệp cũ hoặc nâng gói."
        />
      ) : (
        <CardBody className="flex flex-col gap-5">
          {addons.length > 0 && (
            <ul className="divide-y divide-line">
              {addons.map((addon) => (
                <OwnedAddon key={addon.id} addon={addon} hasPending={hasPending} />
              ))}
            </ul>
          )}
          {offers.length > 0 && (
            <RevealGroup className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
              {offers.map((offer) => (
                <RevealItem key={offer.addonCode} variant="app">
                  <AddonOffer offer={offer} hasPending={hasPending} />
                </RevealItem>
              ))}
            </RevealGroup>
          )}
          {hasPending && (
            <p className="text-xs text-ink-muted">Bạn đang có một yêu cầu chờ thanh toán — huỷ hoặc hoàn tất yêu cầu đó trước.</p>
          )}
        </CardBody>
      )}
    </Card>
  )
}
