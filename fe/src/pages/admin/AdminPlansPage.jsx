import { useState } from 'react'
import { useForm, useWatch } from 'react-hook-form'
import { toast } from 'sonner'
import dayjs from 'dayjs'
import { BookOpenCheck } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge from '../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import { Checkbox, Field, Input, Select } from '../../components/ui/Field.jsx'
import Modal from '../../components/ui/Modal.jsx'
import { QueryState } from '../../components/ui/Feedback.jsx'
import { RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import { useAddPlanPrice, useAdminPlans, useUpdatePlanFeatures, useUpdatePlanLimits } from '../../features/admin/api.js'
import { errorMessage } from '../../lib/api.js'
import { PLAN_FEATURES, PLAN_LIMITS } from '../../lib/labels.js'
import { date, fileSize, money } from '../../lib/format.js'
import StorageAddonsSection from '../../features/admin/components/StorageAddonsSection.jsx'

const NOTICE_DAYS = 30
const MIB = 1024 * 1024
// MAX_STORAGE_BYTES is edited in MB (stored in bytes)
const STORAGE = 'MAX_STORAGE_BYTES'
const toFormValue = (code, value) => (value == null ? '' : code === STORAGE ? Math.round(value / MIB) : value)
const fromFormValue = (code, value) => (value === '' ? null : code === STORAGE ? Number(value) * MIB : Number(value))

function PriceModal({ plan, onClose }) {
  const add = useAddPlanPrice()
  const hasPrice = (cycle) => plan?.prices.some((p) => p.billingCycle === cycle && !p.cancelled)
  const earliest = dayjs()
    .add(NOTICE_DAYS + 1, 'day')
    .format('YYYY-MM-DD')
  const { register, control, handleSubmit } = useForm({
    defaultValues: { billingCycle: 'MONTHLY', priceAmount: '', effectiveFrom: earliest },
  })
  const cycle = useWatch({ control, name: 'billingCycle' })
  const firstPrice = plan && !hasPrice(cycle)
  if (!plan) return <Modal open={false} onClose={onClose} title="" />
  const onSubmit = (v) =>
    add.mutate(
      {
        planCode: plan.planCode,
        billingCycle: v.billingCycle,
        priceAmount: Number(v.priceAmount),
        effectiveFrom: firstPrice ? null : v.effectiveFrom,
      },
      {
        onSuccess: () => {
          toast.success(firstPrice ? 'Đã đặt giá cho gói' : 'Đã lên lịch giá mới và thông báo cho giáo viên đang dùng gói')
          onClose()
        },
        onError: (e) => toast.error(errorMessage(e)),
      },
    )
  return (
    <Modal
      open
      onClose={onClose}
      title={`Đặt giá gói ${plan.planName}`}
      subtitle={
        firstPrice
          ? 'Gói chưa có giá cho chu kỳ này: giá áp dụng ngay.'
          : `Đổi giá phải báo trước ít nhất ${NOTICE_DAYS} ngày. Giáo viên đang trong kỳ đã trả giữ giá cũ đến hết kỳ; hệ thống gửi thông báo ngay và nhắc lại trước 7 ngày.`
      }
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)} disabled={add.isPending}>
            {firstPrice ? 'Đặt giá' : 'Lên lịch giá mới'}
          </Button>
        </>
      }
    >
      <form className="grid grid-cols-1 gap-4 md:grid-cols-2" onSubmit={handleSubmit(onSubmit)} noValidate>
        <Field label="Chu kỳ">
          {(id) => (
            <Select id={id} {...register('billingCycle')}>
              <option value="MONTHLY">Theo tháng</option>
              <option value="YEARLY">Theo năm</option>
            </Select>
          )}
        </Field>
        <Field label="Giá (đ)" required>
          {(id) => <Input id={id} type="number" min="0" step="1000" {...register('priceAmount', { required: true })} />}
        </Field>
        {!firstPrice && (
          <Field label="Áp dụng từ ngày" hint={`Sớm nhất ${date(earliest)}`} className="md:col-span-2">
            {(id) => <Input id={id} type="date" min={earliest} {...register('effectiveFrom', { required: true })} />}
          </Field>
        )}
      </form>
    </Modal>
  )
}

function LimitsModal({ plan, onClose }) {
  const update = useUpdatePlanLimits()
  const { register, handleSubmit } = useForm({
    values: plan ? Object.fromEntries(Object.keys(PLAN_LIMITS).map((code) => [code, toFormValue(code, plan.limits[code])])) : {},
  })
  if (!plan) return <Modal open={false} onClose={onClose} title="" />
  const onSubmit = (v) =>
    update.mutate(
      {
        planCode: plan.planCode,
        limits: Object.fromEntries(Object.entries(v).map(([k, value]) => [k, fromFormValue(k, value)])),
      },
      { onSuccess: () => (toast.success('Đã lưu giới hạn'), onClose()), onError: (e) => toast.error(errorMessage(e)) },
    )
  return (
    <Modal
      open
      onClose={onClose}
      title={`Giới hạn gói ${plan.planName}`}
      subtitle="Để trống = không giới hạn."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)}>
            Lưu
          </Button>
        </>
      }
    >
      <form className="grid grid-cols-1 gap-4 md:grid-cols-2" onSubmit={handleSubmit(onSubmit)}>
        {Object.entries(PLAN_LIMITS).map(([code, label]) => (
          <Field
            key={code}
            label={code === STORAGE ? 'Dung lượng lưu trữ (MB)' : label}
            hint={code === STORAGE ? '1 GB = 1024 MB' : undefined}
          >
            {(id) => <Input id={id} type="number" min="0" {...register(code)} />}
          </Field>
        ))}
      </form>
    </Modal>
  )
}

function FeaturesModal({ plan, onClose }) {
  const update = useUpdatePlanFeatures()
  const [selected, setSelected] = useState(plan.features)
  return (
    <Modal
      open
      onClose={onClose}
      title={`Tính năng gói ${plan.planName}`}
      subtitle="Tính năng gắn với gói (VD: nhắc học phí qua email, phiếu thu không logo)."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button
            variant="solid"
            disabled={update.isPending}
            onClick={() =>
              update.mutate(
                { planCode: plan.planCode, features: selected },
                { onSuccess: () => (toast.success('Đã lưu tính năng'), onClose()), onError: (e) => toast.error(errorMessage(e)) },
              )
            }
          >
            Lưu
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-1">
        {Object.entries(PLAN_FEATURES).map(([code, label]) => (
          <Checkbox
            key={code}
            label={label}
            description={code}
            checked={selected.includes(code)}
            onChange={(e) => setSelected((list) => (e.target.checked ? [...list, code] : list.filter((x) => x !== code)))}
          />
        ))}
      </div>
    </Modal>
  )
}

export default function AdminPlansPage() {
  const plans = useAdminPlans()
  const [priceFor, setPriceFor] = useState(null)
  const [limitsFor, setLimitsFor] = useState(null)
  const [featuresFor, setFeaturesFor] = useState(null)
  const [now] = useState(() => Date.now())
  return (
    <>
      <PageHeader
        icon={BookOpenCheck}
        eyebrow="Quản trị hệ thống"
        title="Gói & giá cước"
        description="4 gói Free / Basic / Pro / Studio. Giá lưu theo phiên bản; thay đổi không sửa lịch sử."
      />
      <QueryState query={plans}>
        {(list) => (
          <RevealGroup className="grid grid-cols-1 gap-5 md:grid-cols-2 xl:grid-cols-4">
            {list.map((p) => {
              const current = (cycle) =>
                p.prices.filter((x) => x.billingCycle === cycle && !x.cancelled && new Date(x.effectiveFrom).getTime() <= now)[0]
              const upcoming = p.prices.filter((x) => !x.cancelled && new Date(x.effectiveFrom).getTime() > now)
              return (
                <RevealItem key={p.planCode} variant="app">
                  <Card className="flex h-full flex-col">
                    <CardHeader title={p.planName} subtitle={`${p.subscriberCount} giáo viên đang dùng`} />
                    <CardBody className="flex flex-1 flex-col gap-4 text-sm">
                      <div>
                        <p className="text-2xl font-bold text-primary">
                          {p.planCode === 'FREE' ? 'Miễn phí' : current('MONTHLY') ? money(current('MONTHLY').priceAmount) : 'Chưa đặt giá'}
                        </p>
                        <p className="text-xs text-ink-muted">
                          {p.planCode === 'FREE' ? 'Gói mặc định của giáo viên mới' : current('MONTHLY') ? '/ tháng' : 'Giá sẽ được thiết lập sau'}
                          {current('YEARLY') ? ` · ${money(current('YEARLY').priceAmount)} / năm` : ''}
                        </p>
                      </div>
                      {upcoming.map((x) => (
                        <p key={x.id} className="rounded-md bg-warning/10 px-3 py-2 text-xs">
                          Giá mới {money(x.priceAmount)}/{x.billingCycle === 'YEARLY' ? 'năm' : 'tháng'} từ {date(x.effectiveFrom)} (đã báo{' '}
                          {date(x.announcedAt)})
                        </p>
                      ))}
                      <div>
                        <p className="mb-1 text-xs font-semibold uppercase tracking-wide text-ink-muted">Giới hạn</p>
                        <ul className="flex flex-col gap-1">
                          {Object.entries(p.limits).map(([code, value]) => (
                            <li key={code} className="flex justify-between gap-2">
                              <span className="text-ink-muted">{PLAN_LIMITS[code] ?? code}</span>
                              <span className="font-medium">{value == null ? '∞' : code === STORAGE ? fileSize(value) : value}</span>
                            </li>
                          ))}
                          {Object.keys(p.limits).length === 0 && <li className="text-ink-muted">Không giới hạn</li>}
                        </ul>
                      </div>
                      <div className="flex flex-wrap gap-1.5">
                        {p.features.map((f) => (
                          <Badge key={f} tone="primary">
                            {PLAN_FEATURES[f] ?? f}
                          </Badge>
                        ))}
                      </div>
                      <div className="mt-auto flex flex-wrap gap-2">
                        {p.planCode !== 'FREE' && (
                          <Button variant="solid" size="xs" onClick={() => setPriceFor(p)}>
                            Đặt / đổi giá
                          </Button>
                        )}
                        <Button variant="secondary" size="xs" onClick={() => setLimitsFor(p)}>
                          Sửa giới hạn
                        </Button>
                        <Button variant="ghost" size="xs" onClick={() => setFeaturesFor(p)}>
                          Tính năng
                        </Button>
                      </div>
                    </CardBody>
                  </Card>
                </RevealItem>
              )
            })}
          </RevealGroup>
        )}
      </QueryState>
      <StorageAddonsSection />
      <PriceModal key={priceFor?.planCode} plan={priceFor} onClose={() => setPriceFor(null)} />
      <LimitsModal plan={limitsFor} onClose={() => setLimitsFor(null)} />
      {featuresFor && <FeaturesModal key={featuresFor.planCode} plan={featuresFor} onClose={() => setFeaturesFor(null)} />}
    </>
  )
}
