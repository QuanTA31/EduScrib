import { useMemo } from 'react'
import { useForm, useWatch } from 'react-hook-form'
import { toast } from 'sonner'
import { BellRing, ExternalLink, Gem, Landmark, QrCode, Settings, Star, Trash2, UserRound } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import { Link } from 'react-router'
import Button from '../../components/ui/Button.jsx'
import Badge from '../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import { Checkbox, Field, Input, Select, Textarea } from '../../components/ui/Field.jsx'
import { QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import {
  useAddBankAccount,
  useBankAccounts,
  useReminderSettings,
  useRemoveBank,
  useSaveReminderSettings,
  useSetDefaultBank,
  useSubscription,
  useTeacherProfile,
  useUpdateTeacherProfile,
} from '../../features/teacher/api.js'
import { errorMessage } from '../../lib/api.js'
import CalendarFeedCard from '../../features/auth/components/CalendarFeedCard.jsx'
import DataDeletionCard from '../../features/auth/components/DataDeletionCard.jsx'
import { ExperiencesCard, ProfileImagesCard } from '../../features/teacher/components/ProfileExtrasCards.jsx'
import PayosCard from '../../features/teacher/components/PayosCard.jsx'
import { PLAN_LIMITS, THEME_COLOR } from '../../lib/labels.js'
import { date, money } from '../../lib/format.js'

// Common VietQR bank BINs (napas.com.vn)
const BANKS = [
  ['970436', 'Vietcombank'],
  ['970415', 'VietinBank'],
  ['970418', 'BIDV'],
  ['970405', 'Agribank'],
  ['970407', 'Techcombank'],
  ['970422', 'MB Bank'],
  ['970416', 'ACB'],
  ['970432', 'VPBank'],
  ['970423', 'TPBank'],
  ['970403', 'Sacombank'],
]

function ProfileCard({ profile }) {
  const update = useUpdateTeacherProfile()
  const values = useMemo(
    () => ({
      ...profile,
      phoneNumber: profile.phoneNumber ?? '',
      headline: profile.headline ?? '',
      biography: profile.biography ?? '',
      honorific: profile.honorific ?? '',
      slogan: profile.slogan ?? '',
      yearsOfExperience: profile.yearsOfExperience ?? '',
      facebookUrl: profile.facebookUrl ?? '',
      youtubeUrl: profile.youtubeUrl ?? '',
      websiteUrl: profile.websiteUrl ?? '',
      themeColor: profile.themeColor ?? 'INDIGO',
    }),
    [profile],
  )
  const { register, control, handleSubmit, formState, setValue } = useForm({ values })
  const theme = useWatch({ control, name: 'themeColor' })
  const url = { pattern: { value: /^$|^https?:\/\/.+/, message: 'Liên kết phải bắt đầu bằng http:// hoặc https://' } }
  const onSubmit = (v) =>
    update.mutate(
      {
        fullName: v.fullName,
        phoneNumber: v.phoneNumber || null,
        publicSlug: v.publicSlug,
        headline: v.headline || null,
        biography: v.biography || null,
        profilePublic: v.profilePublic,
        // Empty strings clear the portfolio extras; 0 clears the years of experience
        honorific: v.honorific.trim(),
        slogan: v.slogan.trim(),
        yearsOfExperience: v.yearsOfExperience === '' ? 0 : Number(v.yearsOfExperience),
        facebookUrl: v.facebookUrl.trim(),
        youtubeUrl: v.youtubeUrl.trim(),
        websiteUrl: v.websiteUrl.trim(),
        themeColor: v.themeColor,
      },
      { onSuccess: () => toast.success('Đã lưu hồ sơ'), onError: (e) => toast.error(errorMessage(e)) },
    )
  return (
    <Card>
      <CardHeader
        icon={UserRound}
        title="1. Hồ sơ & trang giới thiệu"
        subtitle="Thông tin hiển thị với học viên, phụ huynh và trên trang giới thiệu công khai"
        actions={
          <Button variant="ghost" size="xs" to={`/t/${profile.publicSlug}`} target="_blank">
            <ExternalLink className="size-3.5" strokeWidth={1.5} /> Xem trang
          </Button>
        }
      />
      <CardBody>
        <form onSubmit={handleSubmit(onSubmit)} className="grid grid-cols-1 gap-4 md:grid-cols-2" noValidate>
          <Field label="Họ và tên" required error={formState.errors.fullName && 'Nhập họ tên'}>
            {(id) => <Input id={id} {...register('fullName', { required: true })} />}
          </Field>
          <Field label="Email đăng nhập">{(id) => <Input id={id} value={profile.email ?? ''} disabled readOnly />}</Field>
          <Field label="Số điện thoại">{(id) => <Input id={id} type="tel" {...register('phoneNumber')} />}</Field>
          <Field label="Đường dẫn trang giới thiệu" hint={`eduscrib.vn/t/${profile.publicSlug}`}>
            {(id) => <Input id={id} {...register('publicSlug', { required: true })} />}
          </Field>
          <Field label="Danh xưng" hint="VD: Cô, Thầy, ThS. — hiện trước tên trên trang công khai">
            {(id) => <Input id={id} maxLength={30} {...register('honorific')} />}
          </Field>
          <Field label="Số năm kinh nghiệm">
            {(id) => <Input id={id} type="number" min="0" max="80" inputMode="numeric" {...register('yearsOfExperience')} />}
          </Field>
          <Field label="Slogan" hint="Hiện trên trang công khai và phiếu báo cáo tháng" className="md:col-span-2">
            {(id) => <Input id={id} maxLength={200} placeholder="VD: Học chắc nền tảng – tự tin bứt phá" {...register('slogan')} />}
          </Field>
          <Field label="Giới thiệu ngắn" className="md:col-span-2">
            {(id) => <Input id={id} {...register('headline')} />}
          </Field>
          <Field label="Giới thiệu chi tiết" className="md:col-span-2">
            {(id) => <Textarea id={id} rows={4} {...register('biography')} />}
          </Field>
          <Field label="Facebook" error={formState.errors.facebookUrl?.message}>
            {(id) => <Input id={id} type="url" placeholder="https://facebook.com/…" {...register('facebookUrl', url)} />}
          </Field>
          <Field label="YouTube" error={formState.errors.youtubeUrl?.message}>
            {(id) => <Input id={id} type="url" placeholder="https://youtube.com/@…" {...register('youtubeUrl', url)} />}
          </Field>
          <Field label="Website" error={formState.errors.websiteUrl?.message} className="md:col-span-2">
            {(id) => <Input id={id} type="url" placeholder="https://…" {...register('websiteUrl', url)} />}
          </Field>
          <fieldset className="md:col-span-2">
            <legend className="mb-2 text-sm font-semibold text-ink">Màu chủ đạo trang công khai</legend>
            <div className="flex flex-wrap gap-2" role="radiogroup">
              {Object.entries(THEME_COLOR).map(([value, t]) => (
                <button
                  key={value}
                  type="button"
                  role="radio"
                  aria-checked={theme === value}
                  onClick={() => setValue('themeColor', value, { shouldDirty: true })}
                  className={`flex min-h-11 items-center gap-2 rounded-full border px-3.5 text-sm font-semibold transition-colors ${
                    theme === value ? 'border-primary bg-primary-soft text-primary' : 'border-line text-ink-muted hover:bg-app'
                  }`}
                >
                  <span className={`size-4 rounded-full ${t.swatch}`} aria-hidden="true" /> {t.label}
                </button>
              ))}
            </div>
          </fieldset>
          <Checkbox
            className="md:col-span-2"
            label="Công khai trang giới thiệu"
            description="Hiện hồ sơ và các lớp bạn chọn công khai."
            {...register('profilePublic')}
          />
          <div className="md:col-span-2">
            <Button type="submit" variant="solid" disabled={update.isPending}>
              Lưu hồ sơ
            </Button>
          </div>
        </form>
      </CardBody>
    </Card>
  )
}

function BankCard() {
  const accounts = useBankAccounts()
  const add = useAddBankAccount()
  const setDefault = useSetDefaultBank()
  const remove = useRemoveBank()
  const { register, handleSubmit, reset } = useForm({
    defaultValues: { bankBin: '970436', accountNumber: '', accountHolderName: '', defaultAccount: true },
  })
  const onSubmit = (v) =>
    add.mutate(
      { ...v, bankShortName: BANKS.find(([bin]) => bin === v.bankBin)?.[1] ?? 'Ngân hàng' },
      { onSuccess: () => (toast.success('Đã thêm tài khoản'), reset()), onError: (e) => toast.error(errorMessage(e)) },
    )
  return (
    <Card>
      <CardHeader
        icon={Landmark}
        title="2. Tài khoản nhận học phí (VietQR)"
        subtitle="Tài khoản mặc định được in mã VietQR trên phiếu học phí gửi học viên"
      />
      <QueryState query={accounts}>
        {(list) =>
          list.length === 0 ? (
            <p className="px-5 pb-4 text-sm text-ink-muted md:px-6">
              Chưa có tài khoản nào. Thêm tài khoản bên dưới để in mã VietQR trên phiếu.
            </p>
          ) : (
            <ul className="grid grid-cols-1 gap-4 px-5 pt-2 pb-5 md:grid-cols-2 md:px-6">
              {list.map((a) => (
                <li
                  key={a.id}
                  className={`flex flex-col rounded-3xl p-5 ${a.defaultAccount ? 'bg-primary-soft/70 ring-2 ring-primary/20' : 'bg-[#f1f5f9]'}`}
                >
                  <div className="flex items-start justify-between gap-3">
                    <div className="flex items-center gap-3">
                      <span className="inline-flex size-11 items-center justify-center rounded-xl bg-paper text-xs font-extrabold text-primary">
                        {a.bankShortName.slice(0, 3).toUpperCase()}
                      </span>
                      <p className="font-bold text-ink">{a.bankShortName}</p>
                    </div>
                    {a.defaultAccount ? <Badge tone="primary">Mặc định in VietQR</Badge> : <Badge>Dự phòng</Badge>}
                  </div>
                  <p className="mt-4 text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">Số tài khoản</p>
                  <p className="text-2xl font-extrabold tracking-wide text-ink">{a.accountNumber}</p>
                  <p className="mt-2 text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">Chủ tài khoản</p>
                  <p className="font-bold text-ink">{a.accountHolderName}</p>
                  <div className="mt-4 flex gap-2">
                    {!a.defaultAccount && (
                      <Button variant="soft" size="xs" onClick={() => setDefault.mutate(a.id)}>
                        <Star className="size-3.5" strokeWidth={2} /> Đặt làm mặc định
                      </Button>
                    )}
                    <Button variant="danger-ghost" size="xs" onClick={() => remove.mutate(a.id)}>
                      <Trash2 className="size-3.5" strokeWidth={2} /> Xoá
                    </Button>
                  </div>
                </li>
              ))}
            </ul>
          )
        }
      </QueryState>
      <CardBody className="border-t border-line">
        <form onSubmit={handleSubmit(onSubmit)} className="grid grid-cols-1 gap-3 md:grid-cols-2" noValidate>
          <Field label="Ngân hàng">
            {(id) => (
              <Select id={id} {...register('bankBin')}>
                {BANKS.map(([bin, name]) => (
                  <option key={bin} value={bin}>
                    {name}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          <Field label="Số tài khoản">
            {(id) => <Input id={id} inputMode="numeric" {...register('accountNumber', { required: true })} />}
          </Field>
          <Field label="Tên chủ tài khoản" className="md:col-span-2">
            {(id) => <Input id={id} placeholder="NGUYEN THU HA" {...register('accountHolderName', { required: true })} />}
          </Field>
          <div className="flex flex-col gap-2 md:col-span-2 md:flex-row md:items-center md:justify-between">
            <Checkbox label="Đặt làm mặc định" {...register('defaultAccount')} />
            <Button type="submit" variant="solid" size="sm" disabled={add.isPending}>
              Thêm tài khoản
            </Button>
          </div>
        </form>
      </CardBody>
    </Card>
  )
}

function ReminderCard() {
  const settings = useReminderSettings()
  const save = useSaveReminderSettings()
  const { register, handleSubmit } = useForm({ values: settings.data })
  const onSubmit = (v) =>
    save.mutate(
      {
        enabled: v.enabled,
        daysBeforeDue: Number(v.daysBeforeDue),
        firstOverdueAfterDays: Number(v.firstOverdueAfterDays),
        repeatOverdueEveryDays: Number(v.repeatOverdueEveryDays),
        maxOverdueReminders: Number(v.maxOverdueReminders),
      },
      { onSuccess: () => toast.success('Đã lưu cài đặt nhắc học phí'), onError: (e) => toast.error(errorMessage(e)) },
    )
  return (
    <Card>
      <CardHeader
        icon={BellRing}
        title="4. Nhắc học phí tự động"
        subtitle="Gửi lúc 8:00 hằng ngày qua thông báo trong app và email cho học viên có tài khoản (phụ huynh xem chung)."
      />
      <QueryState query={settings}>
        {(s) => (
          <CardBody>
            <form onSubmit={handleSubmit(onSubmit)} className="grid grid-cols-1 gap-3 sm:grid-cols-2" noValidate>
              <Checkbox className="sm:col-span-2" label="Bật nhắc học phí" {...register('enabled')} />
              <Field label="Nhắc trước hạn (ngày)">
                {(id) => <Input id={id} type="number" min="0" max="30" {...register('daysBeforeDue')} />}
              </Field>
              <Field label="Nhắc quá hạn sau (ngày)">
                {(id) => <Input id={id} type="number" min="0" max="60" {...register('firstOverdueAfterDays')} />}
              </Field>
              <Field label="Lặp lại mỗi (ngày)">
                {(id) => <Input id={id} type="number" min="1" max="60" {...register('repeatOverdueEveryDays')} />}
              </Field>
              <Field label="Số lần nhắc quá hạn tối đa">
                {(id) => <Input id={id} type="number" min="0" max="10" {...register('maxOverdueReminders')} />}
              </Field>
              <p className="text-xs text-ink-muted sm:col-span-2">
                {s.emailIncluded
                  ? 'Gói của bạn gửi nhắc trong ứng dụng và qua email (cả email phụ huynh nếu có).'
                  : 'Gói hiện tại chỉ nhắc trong ứng dụng; nâng gói để gửi thêm email.'}{' '}
                Học viên không tài khoản không nhận thông báo.
              </p>
              <div className="sm:col-span-2">
                <Button type="submit" variant="solid" size="sm" disabled={save.isPending}>
                  Lưu
                </Button>
              </div>
            </form>
          </CardBody>
        )}
      </QueryState>
    </Card>
  )
}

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

function SummaryTiles() {
  const profile = useTeacherProfile()
  const accounts = useBankAccounts()
  const reminder = useReminderSettings()
  const plan = useSubscription()
  const bank = accounts.data?.find((a) => a.defaultAccount)
  const tiles = [
    { href: '#ho-so', icon: UserRound, label: 'Tài khoản', value: profile.data?.fullName ?? '…' },
    { href: '#vietqr', icon: QrCode, label: 'VietQR thu hộ', value: bank ? `${bank.bankShortName} (đang bật)` : 'Chưa thiết lập' },
    {
      href: '#nhac-phi',
      icon: BellRing,
      label: 'Nhắc phí',
      value: reminder.data ? (reminder.data.enabled ? 'Email & in-app (bật)' : 'Đang tắt') : '…',
    },
    { href: '#goi', icon: Gem, label: 'Gói đang dùng', value: plan.data?.planName ?? '…' },
  ]
  return (
    <div className="mb-6 grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
      {tiles.map((t) => (
        <a
          key={t.href}
          href={t.href}
          className="surface flex items-center gap-3 rounded-2xl p-4 transition-colors hover:ring-2 hover:ring-primary/20"
        >
          <span className="inline-flex size-11 shrink-0 items-center justify-center rounded-xl bg-primary-soft text-primary">
            <t.icon className="size-5" strokeWidth={1.75} />
          </span>
          <span className="min-w-0">
            <span className="block text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">{t.label}</span>
            <span className="block truncate font-bold text-ink">{t.value}</span>
          </span>
        </a>
      ))}
    </div>
  )
}

export default function SettingsPage() {
  const profile = useTeacherProfile()
  return (
    <>
      <PageHeader
        eyebrow="Hệ thống & bảo mật"
        icon={Settings}
        title="Cài đặt tài khoản & hệ thống"
        description="Quản lý hồ sơ cá nhân, tài khoản nhận học phí VietQR, thanh toán online PayOS, nhắc học phí tự động và đồng bộ lịch."
      />
      <SummaryTiles />
      <div className="grid grid-cols-1 gap-6 xl:grid-cols-3">
        <div className="flex flex-col gap-6 xl:col-span-2">
          <Reveal variant="app" id="ho-so" className="scroll-mt-28">
            <QueryState query={profile}>{(p) => <ProfileCard profile={p} />}</QueryState>
          </Reveal>
          {profile.data && (
            <Reveal variant="app">
              <ProfileImagesCard profile={profile.data} />
            </Reveal>
          )}
          <Reveal variant="app">
            <ExperiencesCard />
          </Reveal>
          <Reveal variant="app" id="vietqr" className="scroll-mt-28">
            <BankCard />
          </Reveal>
          <Reveal variant="app" id="payos" className="scroll-mt-28">
            <PayosCard title="3. Thanh toán online PayOS" />
          </Reveal>
          <Reveal variant="app" id="nhac-phi" className="scroll-mt-28">
            <ReminderCard />
          </Reveal>
        </div>
        <div className="flex flex-col gap-6">
          <Reveal variant="app" id="goi" className="scroll-mt-28">
            <PlanCard />
          </Reveal>
          <Reveal variant="app">
            <CalendarFeedCard description="Tất cả buổi dạy của bạn, 30 ngày trước đến 8 tuần tới." />
          </Reveal>
          <Reveal variant="app">
            <DataDeletionCard consequence="Khi xoá, bạn không đăng nhập được nữa; sau 30 ngày, thông tin đăng nhập, liên hệ và trang giới thiệu của bạn bị xoá hẳn. Hãy xuất dữ liệu (Excel học viên, học phí, bảng điểm) trước khi gửi yêu cầu." />
          </Reveal>
        </div>
      </div>
    </>
  )
}
