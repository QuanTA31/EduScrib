import dayjs from 'dayjs'
import 'dayjs/locale/vi'
import utc from 'dayjs/plugin/utc'
import timezone from 'dayjs/plugin/timezone'
import isoWeek from 'dayjs/plugin/isoWeek'

dayjs.extend(utc)
dayjs.extend(timezone)
dayjs.extend(isoWeek)
dayjs.locale('vi')

export const TZ = 'Asia/Ho_Chi_Minh'

export const day = (value) => dayjs(value).tz(TZ)

const moneyFormat = new Intl.NumberFormat('vi-VN')

export const money = (amount) => (amount == null ? '—' : `${moneyFormat.format(amount)} đ`)

export const compactMoney = (amount) => {
  if (amount == null) return '—'
  if (Math.abs(amount) >= 1_000_000) return `${(amount / 1_000_000).toLocaleString('vi-VN', { maximumFractionDigits: 1 })} tr`
  if (Math.abs(amount) >= 1_000) return `${Math.round(amount / 1_000)}k`
  return `${amount}`
}

export const date = (value) => (value ? dayjs(value).tz(TZ).format('DD/MM/YYYY') : '—')
export const dateTime = (value) => (value ? dayjs(value).tz(TZ).format('DD/MM/YYYY HH:mm') : '—')
export const time = (value) => (value ? dayjs(value).tz(TZ).format('HH:mm') : '—')
export const shortTime = (hhmmss) => (hhmmss ? hhmmss.slice(0, 5) : '')
export const isoDate = (value) => dayjs(value).format('YYYY-MM-DD')

/** Billing period label: "Tháng MM/yyyy" for a whole calendar month, otherwise "dd/MM/yyyy – dd/MM/yyyy". */
export const periodLabel = (start, end) => {
  if (!start || !end) return '—'
  const from = dayjs(start)
  const to = dayjs(end)
  if (from.date() === 1 && from.isSame(to, 'month') && to.date() === to.endOf('month').date()) return `Tháng ${from.format('MM/YYYY')}`
  return `${from.format('DD/MM/YYYY')} – ${to.format('DD/MM/YYYY')}`
}

export const DAY_LABELS = { 1: 'Thứ 2', 2: 'Thứ 3', 3: 'Thứ 4', 4: 'Thứ 5', 5: 'Thứ 6', 6: 'Thứ 7', 7: 'Chủ nhật' }
export const DAY_SHORT = { 1: 'T2', 2: 'T3', 3: 'T4', 4: 'T5', 5: 'T6', 6: 'T7', 7: 'CN' }

export const slotsLabel = (slots = []) =>
  slots.map((s) => `${DAY_SHORT[s.dayOfWeek]} ${shortTime(s.startTime)}–${shortTime(s.endTime)}`).join(' · ')

export const FEE_MODEL_LABELS = {
  MONTHLY: 'Theo tháng',
  PER_SESSION: 'Theo buổi',
  PREPAID_PACKAGE: 'Gói buổi trả trước',
}

export const feeLabel = (model, amount, packageCount) => {
  if (!model) return '—'
  if (model === 'MONTHLY') return `${money(amount)} / tháng`
  if (model === 'PER_SESSION') return `${money(amount)} / buổi`
  return `${money(amount)} / gói${packageCount ? ` ${packageCount} buổi` : ''}`
}

export const score = (value) =>
  value == null ? '—' : Number(value).toLocaleString('vi-VN', { maximumFractionDigits: 2, minimumFractionDigits: 0 })

export const initials = (name = '') =>
  name
    .trim()
    .split(/\s+/)
    .slice(-2)
    .map((part) => part[0]?.toUpperCase())
    .join('')

/** <input type="datetime-local"> value (Vietnam time) ↔ ISO instant. */
export const toLocalInput = (instant) => (instant ? dayjs(instant).tz(TZ).format('YYYY-MM-DDTHH:mm') : '')
export const fromLocalInput = (value) => (value ? dayjs.tz(value, TZ).toISOString() : null)

/** 7.5 → "7,5"; null → "—". */
export const points = (value) =>
  value == null ? '—' : Number(value).toLocaleString('vi-VN', { maximumFractionDigits: 2, minimumFractionDigits: 0 })

export const fileSize = (bytes) => {
  if (bytes == null) return '—'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(1).replace('.', ',')} MB`
  return `${(bytes / 1024 / 1024 / 1024).toFixed(1).replace(/\.0$/, '').replace('.', ',')} GB`
}

/** Query params without empty values (''/null/undefined, blank strings) so cache keys and URLs stay clean. */
export const compactParams = (params) =>
  Object.fromEntries(Object.entries(params).filter(([, v]) => v != null && String(v).trim() !== ''))

/** `count` months as 'yyyy-MM', newest first, starting `ahead` months after the current one. */
export const recentMonths = (count, ahead = 0) =>
  Array.from({ length: count }, (_, i) => day(new Date()).add(ahead - i, 'month').format('YYYY-MM'))

/** '2026-10' → 'tháng 10/2026'. */
export const monthLabel = (yyyyMm) => `tháng ${yyyyMm.slice(5)}/${yyyyMm.slice(0, 4)}`

// Choice label of a single-choice question: 0 → A, 1 → B…
export const choiceLetter = (index) => String.fromCharCode(65 + index)
