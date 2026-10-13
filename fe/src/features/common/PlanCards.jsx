import { Check } from 'lucide-react'
import Button from '../../components/ui/Button.jsx'
import { ErrorState, Skeleton } from '../../components/ui/Feedback.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import { usePublicPlans, usePublicStorageAddons } from './api.js'
import { PLAN_FEATURES } from '../../lib/labels.js'
import { fileSize, money } from '../../lib/format.js'

const LIMIT_TEXT = {
  MAX_ACTIVE_STUDENTS: (v) => `Tối đa ${v} học viên đang học`,
  MAX_OPEN_CLASSES: (v) => `Tối đa ${v} lớp đang mở`,
  MAX_RECEIPTS_PER_MONTH: (v) => `${v} phiếu thu mỗi tháng`,
  MAX_STORAGE_BYTES: (v) => `${fileSize(v)} lưu trữ`,
}

// Text of an unlimited (null) limit; codes without a text here are not shown
const UNLIMITED_TEXT = {
  MAX_ACTIVE_STUDENTS: 'Không giới hạn học viên',
  MAX_OPEN_CLASSES: 'Không giới hạn lớp',
  MAX_RECEIPTS_PER_MONTH: 'Không giới hạn phiếu thu',
  MAX_STORAGE_BYTES: 'Không giới hạn dung lượng',
}

const HIGHLIGHT = 'PRO'
const GIB = 1024 * 1024 * 1024

// Public plan cards (prices and limits come from the admin-managed plan table)
export default function PlanCards() {
  const plans = usePublicPlans()
  const addons = usePublicStorageAddons()
  if (plans.isPending) return <Skeleton className="h-96 rounded-3xl" />
  if (plans.isError) return <ErrorState error={plans.error} onRetry={() => plans.refetch()} />

  // Paid add-on tiers sorted by size (the offer DTO carries no display order); the Free row is display-only (storage limit of the FREE plan, not purchasable)
  const tiers = [...(addons.data ?? [])].sort((a, b) => a.extraBytes - b.extraBytes)
  const freeLimits = JSON.parse(plans.data.find((p) => p.planCode === 'FREE')?.limitsJson || '{}')
  const freeBytes = freeLimits.MAX_STORAGE_BYTES ?? null

  return (
    <>
      <Reveal>
        <p className="mx-auto mb-6 max-w-3xl text-center text-sm text-ink-muted">
          <span className="font-semibold text-ink">Mọi gói đều có:</span> lớp học & lịch dạy, điểm danh, bài kiểm tra chấm tự động, phiếu học phí kèm
          VietQR, cổng học viên cho phụ huynh.
        </p>
      </Reveal>
      <RevealGroup
        className={`grid grid-cols-1 items-stretch gap-5 md:grid-cols-2 ${plans.data.length > 3 ? 'xl:grid-cols-4' : 'lg:grid-cols-3'}`}
      >
        {plans.data.map((p) => {
          const limits = JSON.parse(p.limitsJson || '{}')
          const features = JSON.parse(p.featuresJson || '[]')
          const highlighted = p.planCode === HIGHLIGHT
          const items = [
            ...Object.entries(limits)
              .filter(([code]) => LIMIT_TEXT[code])
              .map(([code, value]) => (value == null ? UNLIMITED_TEXT[code] : LIMIT_TEXT[code](value))),
            ...(Object.keys(limits).length === 0 ? ['Không giới hạn học viên và lớp'] : []),
            ...features.map((f) => PLAN_FEATURES[f] ?? f),
          ]
          return (
            <RevealItem key={p.planCode} className="relative">
              {highlighted && (
                <span className="absolute -top-3 left-1/2 z-10 -translate-x-1/2 rounded-full bg-primary px-3 py-1 text-[11px] font-bold tracking-[0.06em] text-white uppercase">
                  Đề xuất
                </span>
              )}
              <article
                className={`flex h-full flex-col rounded-3xl bg-paper p-6 md:p-7 ${
                  highlighted ? 'border-2 border-primary shadow-float' : 'surface'
                }`}
              >
                <p className={`text-lg font-bold ${highlighted ? 'text-primary' : 'text-ink'}`}>{p.planName}</p>
                {p.description && <p className="mt-1 text-sm text-ink-muted">{p.description}</p>}
                <p className={`mt-5 text-4xl font-extrabold tracking-tight ${highlighted ? 'text-primary' : 'text-ink'}`}>
                  {p.planCode === 'FREE' ? 'Miễn phí' : p.monthlyPrice != null ? money(p.monthlyPrice) : 'Sắp công bố'}
                  {p.monthlyPrice != null && p.planCode !== 'FREE' && (
                    <span className="text-base font-medium text-ink-muted"> / tháng</span>
                  )}
                </p>
                {p.yearlyPrice != null && <p className="mt-1 text-sm text-ink-muted">hoặc {money(p.yearlyPrice)} / năm</p>}
                <ul className="mt-6 mb-7 flex flex-col gap-2.5 text-sm">
                  {items.map((text) => (
                    <li key={text} className="flex gap-2.5 text-ink">
                      <Check className="mt-0.5 size-4 shrink-0 text-primary" strokeWidth={2.5} />
                      {text}
                    </li>
                  ))}
                </ul>
                <Button to="/register" variant={highlighted ? 'primary' : 'soft'} className="mt-auto w-full">
                  {p.planCode === 'FREE' ? 'Bắt đầu miễn phí' : `Chọn gói ${p.planName}`}
                </Button>
              </article>
            </RevealItem>
          )
        })}
      </RevealGroup>
      {tiers.length > 0 && (
        <Reveal className="mx-auto mt-12 max-w-3xl">
          <h3 className="text-lg font-bold text-ink">Cần thêm dung lượng?</h3>
          <p className="mt-1 text-sm text-ink-muted">Mua thêm dung lượng lưu trữ, dùng kèm bất kỳ gói nào.</p>
          <div className="mt-4 hidden grid-cols-4 gap-3 border-b border-line pb-2 text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase sm:grid">
            <span>Dung lượng</span>
            <span className="text-right">Giá / tháng</span>
            <span className="text-right">Giá / năm</span>
            <span className="text-right">Giá / GB</span>
          </div>
          <ul className="divide-y divide-line">
            {freeBytes != null && freeBytes > 0 && (
              <li className="grid grid-cols-2 gap-x-3 gap-y-1 py-3 text-sm sm:grid-cols-4">
                <span className="font-semibold text-ink">Free · {fileSize(freeBytes)}</span>
                <span className="text-right text-ink sm:text-right">0đ</span>
                <span className="col-span-2 text-xs text-ink-muted sm:col-span-2 sm:text-right">Có sẵn trong gói Free, không cần mua</span>
              </li>
            )}
            {tiers.map((a) => (
              <li key={a.addonCode} className="grid grid-cols-2 gap-x-3 gap-y-1 py-3 text-sm sm:grid-cols-4">
                <span className="font-semibold text-ink">+{fileSize(a.extraBytes)}</span>
                <span className="text-right text-ink">{money(a.monthlyPrice)}</span>
                <span className="text-ink-muted sm:text-right">{money(a.yearlyPrice)} / năm</span>
                <span className="text-right text-ink-muted">{money(Math.round(a.monthlyPrice / (a.extraBytes / GIB)))} / GB</span>
              </li>
            ))}
          </ul>
        </Reveal>
      )}
    </>
  )
}
