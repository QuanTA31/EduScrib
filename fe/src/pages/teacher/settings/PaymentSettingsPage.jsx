import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { BellRing, Landmark, Star, Trash2 } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Checkbox, Field, Input, Select } from '../../../components/ui/Field.jsx'
import { QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import {
  useAddBankAccount,
  useBankAccounts,
  useReminderSettings,
  useRemoveBank,
  useSaveReminderSettings,
  useSetDefaultBank,
} from '../../../features/teacher/api.js'
import { errorMessage } from '../../../lib/api.js'
import PayosCard from '../../../features/teacher/components/PayosCard.jsx'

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

/** VietQR bank accounts of the teacher plus the add form. */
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
        title="Tài khoản nhận học phí (VietQR)"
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

/** Automatic tuition reminder settings. */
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
        title="Nhắc học phí tự động"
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

// Settings tab: how the teacher collects tuition (VietQR, PayOS, reminders).
export default function PaymentSettingsPage() {
  return (
    <div className="flex max-w-4xl flex-col gap-6">
      <Reveal variant="app">
        <BankCard />
      </Reveal>
      <Reveal variant="app">
        <PayosCard title="Thanh toán online PayOS" />
      </Reveal>
      <Reveal variant="app">
        <ReminderCard />
      </Reveal>
    </div>
  )
}
