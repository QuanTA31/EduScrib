import { ArrowRight, BadgeCheck, CalendarClock, CircleCheck, ReceiptText, Sparkles, UserRound, Video } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import Container from '../../../components/ui/Container.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'

const STATS = [
  { label: 'Sĩ số đang học', value: '48', suffix: '/50' },
  { label: 'Chuyên cần 30 ngày', value: '96,4%' },
  { label: 'Đã thu học phí T10', value: '92%', accent: true },
]

// Illustrative teacher dashboard (sample data) shown next to the hero copy
function DashboardPreview() {
  return (
    <div className="surface relative rounded-[28px] p-5 shadow-float md:p-6">
      <p className="mb-4 inline-block rounded-full bg-amber-100 px-2.5 py-1 text-[11px] font-bold text-amber-800">Giao diện minh hoạ · dữ liệu mẫu</p>
      <div className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <span className="inline-flex size-11 items-center justify-center rounded-full bg-primary-soft text-primary">
            <UserRound className="size-5" strokeWidth={1.75} />
          </span>
          <div className="leading-tight">
            <p className="font-bold text-ink">Tên giáo viên</p>
            <p className="text-xs text-ink-muted">Môn giảng dạy · Nhóm lớp</p>
          </div>
        </div>
        <span className="rounded-full bg-accent-soft px-2.5 py-1 text-[11px] font-bold text-accent-strong">Hôm nay 3 buổi</span>
      </div>
      <div className="mt-5 grid grid-cols-3 gap-2.5">
        {STATS.map((s) => (
          <div key={s.label} className="rounded-2xl bg-[#f1f5f9] p-3">
            <p className="text-[10px] leading-tight font-semibold text-ink-muted sm:text-[11px]">{s.label}</p>
            <p className={`mt-1.5 text-lg font-extrabold sm:text-2xl ${s.accent ? 'text-accent-strong' : 'text-primary'}`}>
              {s.value}
              {s.suffix && <span className="text-xs font-semibold text-ink-muted">{s.suffix}</span>}
            </p>
          </div>
        ))}
      </div>
      <div className="mt-4 rounded-2xl bg-primary p-4 text-white shadow-glow md:p-5">
        <p className="flex items-center gap-1.5 text-[11px] font-bold tracking-[0.06em] text-white/75 uppercase">
          <CalendarClock className="size-3.5" strokeWidth={2} /> Buổi học tiếp theo · 18:00
        </p>
        <p className="mt-1.5 text-base font-bold md:text-lg">Toán 6A – Phân số và số thập phân</p>
        <div className="mt-3 flex flex-wrap items-center gap-2 text-xs">
          <span className="inline-flex items-center gap-1 rounded-full bg-white/15 px-2.5 py-1">
            <Video className="size-3.5" strokeWidth={2} /> Phòng Google Meet
          </span>
          <span className="inline-flex items-center gap-1 rounded-full bg-white/15 px-2.5 py-1">
            <CircleCheck className="size-3.5" strokeWidth={2} /> Điểm danh 1 chạm
          </span>
        </div>
      </div>
      <div className="mt-4 flex items-center gap-3 rounded-2xl border border-line p-3">
        <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-xl bg-success/10 text-success">
          <ReceiptText className="size-5" strokeWidth={1.75} />
        </span>
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-semibold text-ink">Tên học viên · Học phí tháng</p>
          <p className="truncate text-xs text-ink-muted">Chuyển khoản qua mã VietQR</p>
        </div>
        <span className="shrink-0 rounded-full bg-[#ecfdf5] px-2.5 py-1 text-xs font-bold text-success">+1.200.000 đ</span>
      </div>
    </div>
  )
}

export default function Hero() {
  return (
    <section className="relative overflow-hidden bg-gradient-to-b from-lavender via-app to-app">
      <div className="pointer-events-none absolute -top-40 right-0 size-[36rem] rounded-full bg-primary/10 blur-[120px]" aria-hidden="true" />
      <Container className="relative grid grid-cols-1 items-center gap-12 pt-12 pb-16 md:pt-20 md:pb-24 lg:grid-cols-[1.05fr_1fr]">
        <Reveal>
          <span className="inline-flex items-center gap-2 rounded-full bg-primary-soft px-3.5 py-1.5 text-xs font-bold tracking-[0.06em] text-primary uppercase">
            <Sparkles className="size-3.5" strokeWidth={2} /> Lớp học số hoá trọn vòng đời
          </span>
          <h1 className="mt-5 text-[2.25rem] leading-[1.1] font-extrabold tracking-tight text-balance text-ink sm:text-5xl lg:text-[3.5rem]">
            Trợ lý đắc lực cho <span className="text-primary">giáo viên độc lập</span> & gia sư hiện đại
          </h1>
          <p className="mt-5 max-w-xl text-lg leading-relaxed text-ink-muted">
            Lớp học, lịch dạy, điểm danh, bài kiểm tra, bảng điểm và học phí VietQR trên một web app — thay cho Zalo, Drive, Excel và
            Google Form rời rạc.
          </p>
          <div className="mt-8 flex flex-col gap-3 sm:flex-row">
            <Button to="/register" size="lg">
              Dùng thử miễn phí <ArrowRight className="size-5" strokeWidth={2} />
            </Button>
            <Button href="#tinh-nang" variant="secondary" size="lg">
              Xem tính năng
            </Button>
          </div>
          <ul className="mt-6 flex flex-wrap gap-x-6 gap-y-2 text-sm font-medium text-ink-muted">
            <li className="flex items-center gap-1.5">
              <BadgeCheck className="size-4 text-primary" strokeWidth={2} /> Không cần thẻ thanh toán
            </li>
            <li className="flex items-center gap-1.5">
              <BadgeCheck className="size-4 text-primary" strokeWidth={2} /> Học viên & phụ huynh dùng miễn phí
            </li>
          </ul>
        </Reveal>
        <Reveal delay={0.1}>
          <DashboardPreview />
        </Reveal>
      </Container>
    </section>
  )
}
