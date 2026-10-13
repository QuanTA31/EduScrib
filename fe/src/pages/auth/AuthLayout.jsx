import { Link } from 'react-router'
import { ArrowLeft, Banknote, CalendarCheck, ListChecks } from 'lucide-react'
import { Reveal } from '../../components/ui/Reveal.jsx'
import Logo from '../../components/ui/Logo.jsx'

const FEATURES = [
  { icon: CalendarCheck, title: 'Lịch học & điểm danh', text: 'Lịch tuần, cảnh báo trùng giờ, điểm danh từng buổi và feed lịch cho Google Calendar.' },
  { icon: ListChecks, title: 'Bài kiểm tra chấm tự động', text: 'Ngân hàng câu hỏi trắc nghiệm theo phân vùng và độ khó, bốc đề ngẫu nhiên, làm bài bằng link + mã, chấm tự động khi nộp.' },
  { icon: Banknote, title: 'Học phí & VietQR', text: 'Phiếu học phí theo tháng / buổi / gói, mã VietQR để chuyển khoản, nhắc nợ qua email.' },
]

function BrandPanel({ headline, highlight, description }) {
  return (
    // Spacing shrinks on short screens (short / tiny variants) so the panel always fits one screen
    <div className="dot-grid-dark relative hidden min-h-0 flex-col overflow-hidden bg-night px-12 py-10 short:py-7 lg:flex xl:px-16">
      <div className="pointer-events-none absolute -top-40 -right-40 size-[32rem] rounded-full bg-primary/30 blur-[120px]" aria-hidden="true" />
      <div className="pointer-events-none absolute -bottom-48 -left-24 size-[28rem] rounded-full bg-[#7c3aed]/25 blur-[120px]" aria-hidden="true" />
      <Logo tone="dark" subtitle="Nền tảng quản lý giảng dạy" className="relative" />
      <Reveal variant="app" className="relative my-auto py-10 short:py-6">
        <span className="inline-flex items-center gap-2 rounded-full border border-white/15 bg-white/5 px-3.5 py-1.5 text-sm text-white/85">
          <span className="size-2 rounded-full bg-[#34d399]" aria-hidden="true" /> Dành cho giáo viên, gia sư & học viên
        </span>
        <h2 className="mt-6 max-w-lg text-5xl leading-[1.08] font-extrabold tracking-tight text-white short:mt-4 short:text-[2.5rem]">
          {headline}{' '}
          <span className="bg-gradient-to-r from-primary-light to-[#f0abfc] bg-clip-text text-transparent">{highlight}</span>
        </h2>
        <p className="mt-5 max-w-lg text-lg leading-relaxed text-white/65 short:mt-3 short:text-base">{description}</p>
        <ul className="mt-9 flex max-w-lg flex-col gap-3 short:mt-6 short:gap-2">
          {FEATURES.map((f) => (
            <li key={f.title} className="flex gap-4 rounded-2xl border border-white/10 bg-white/[0.04] p-4 short:items-center short:p-3">
              <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-xl bg-primary/25 text-primary-light">
                <f.icon className="size-5" strokeWidth={1.75} aria-hidden="true" />
              </span>
              <span>
                <span className="block font-semibold text-white">{f.title}</span>
                <span className="mt-0.5 block text-sm leading-relaxed text-white/60 tiny:hidden">{f.text}</span>
              </span>
            </li>
          ))}
        </ul>
      </Reveal>
      <p className="relative border-t border-white/10 pt-6 text-sm text-white/45 short:pt-4">
        © {new Date().getFullYear()} EduScrib · Không cần thẻ thanh toán để bắt đầu
      </p>
    </div>
  )
}

// Split layout (login, register): midnight brand panel on the left (lg+), form on the right.
// On lg+ the page is exactly one screen tall (h-dvh); a form taller than the screen scrolls inside
// its own column instead of stretching the whole page.
export default function AuthLayout({ title, description, panel = {}, children }) {
  return (
    <div className="grid min-h-dvh grid-cols-1 bg-app lg:h-dvh lg:grid-cols-[minmax(0,0.85fr)_minmax(0,1fr)]">
      <BrandPanel
        headline={panel.headline ?? 'Dạy học trọn vẹn'}
        highlight={panel.highlight ?? 'trên một nền tảng'}
        description={
          panel.description ??
          'Lớp học, lịch dạy, bài kiểm tra, bảng điểm và học phí — không cần Zalo, Drive, Excel rời rạc.'
        }
      />
      <div className="flex min-h-0 flex-col px-5 py-6 sm:px-10 short:py-4 lg:overflow-y-auto">
        <Logo className="lg:hidden" />
        <div className="flex flex-1 items-center justify-center py-8 short:py-5 lg:py-12 lg:short:py-4">
          <Reveal variant="app" className="w-full max-w-xl">
            <h1 className="text-[1.75rem] leading-tight font-extrabold tracking-tight text-ink sm:text-4xl short:sm:text-[2rem]">{title}</h1>
            {description && <p className="mt-2 text-base text-ink-muted">{description}</p>}
            <div className="mt-8 short:mt-5">{children}</div>
          </Reveal>
        </div>
      </div>
    </div>
  )
}

const STRIPES = {
  primary: 'from-primary to-[#7c3aed]',
  danger: 'from-danger to-accent',
  success: 'from-success to-[#34d399]',
}

// Centered card layout (forgot / reset / change password, welcome, 2FA): light canvas, logo header,
// one white card with a coloured top stripe, a chip, title and content.
export function AuthCard({ chip, chipIcon: ChipIcon, tone = 'primary', icon: Icon, title, description, back, children }) {
  return (
    <div className="flex min-h-dvh flex-col bg-app">
      <header className="mx-auto flex w-full max-w-6xl items-center justify-between px-5 pt-6 sm:px-8 short:pt-4">
        <Logo subtitle="Cổng tài khoản" />
      </header>
      <main className="flex flex-1 items-center justify-center px-4 py-10 short:py-5">
        <Reveal variant="app" className="w-full max-w-xl">
          <div className="surface overflow-hidden rounded-[28px]">
            <div className={`h-1.5 bg-gradient-to-r ${STRIPES[tone]}`} aria-hidden="true" />
            <div className="px-6 py-8 sm:px-10 sm:py-10 short:py-6 sm:short:py-7">
              {Icon && (
                <span
                  className={`mb-5 inline-flex size-16 items-center justify-center rounded-full short:mb-4 short:size-14 ${
                    tone === 'danger' ? 'bg-danger/10 text-danger' : tone === 'success' ? 'bg-success/10 text-success' : 'bg-primary-soft text-primary'
                  }`}
                >
                  <Icon className="size-8" strokeWidth={1.6} aria-hidden="true" />
                </span>
              )}
              {chip && (
                <span
                  className={`mb-4 flex w-fit items-center gap-1.5 rounded-full px-3 py-1 text-xs font-bold ${
                    tone === 'danger' ? 'bg-danger/10 text-danger' : 'bg-primary-soft text-primary'
                  }`}
                >
                  {ChipIcon && <ChipIcon className="size-3.5" strokeWidth={2} aria-hidden="true" />}
                  {chip}
                </span>
              )}
              <h1 className="text-[1.75rem] leading-tight font-extrabold tracking-tight text-ink sm:text-[2rem]">{title}</h1>
              {description && <p className="mt-2 text-base leading-relaxed text-ink-muted">{description}</p>}
              <div className="mt-7 short:mt-5">{children}</div>
              {back && (
                <p className="mt-6 text-center short:mt-3">
                  <Link to={back.to} className="inline-flex min-h-11 items-center gap-1.5 text-sm font-semibold text-primary hover:underline">
                    <ArrowLeft className="size-4" strokeWidth={2} aria-hidden="true" /> {back.label}
                  </Link>
                </p>
              )}
            </div>
          </div>
        </Reveal>
      </main>
      <footer className="px-5 pb-6 text-center text-xs text-ink-muted short:pb-4">© {new Date().getFullYear()} EduScrib</footer>
    </div>
  )
}
