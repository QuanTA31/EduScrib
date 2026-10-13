import { ArrowLeft, ArrowRight, BookOpenText, Compass, GraduationCap, Home, Presentation, Tag } from 'lucide-react'
import { Link, useNavigate } from 'react-router'
import Button from '../../components/ui/Button.jsx'
import Logo from '../../components/ui/Logo.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'

const LINKS = [
  { to: '/app', icon: Presentation, title: 'Cổng giáo viên', path: '/app', text: 'Quản lý lớp học, lịch dạy, bài kiểm tra và học phí.' },
  { to: '/learn', icon: GraduationCap, title: 'Cổng học viên', path: '/learn', text: 'Xem lịch học, tài liệu, bảng điểm và làm bài kiểm tra.' },
  { to: '/bang-gia', icon: Tag, title: 'Bảng giá & gói', path: '/bang-gia', text: 'Các gói dành cho giáo viên và gia sư tự do.' },
]

export default function NotFoundPage() {
  const navigate = useNavigate()
  return (
    <div className="flex min-h-dvh flex-col bg-app">
      <header className="mx-auto flex w-full max-w-7xl items-center justify-between px-5 pt-5 sm:px-8 short:pt-3">
        <Logo />
        <Link to="/" className="hidden min-h-11 items-center gap-2 text-sm font-semibold text-ink hover:text-primary sm:inline-flex">
          <ArrowLeft className="size-4" strokeWidth={2} /> Quay lại trang chủ
        </Link>
      </header>
      <main className="mx-auto flex w-full max-w-5xl flex-1 flex-col items-center justify-center px-5 py-6 text-center md:py-8 short:py-5">
        <Reveal variant="app" className="flex flex-col items-center">
          <div className="relative flex items-center justify-center">
            <span className="text-[7rem] leading-none font-extrabold tracking-tighter text-ink/[0.07] select-none sm:text-[10rem] short:sm:text-[8.5rem]" aria-hidden="true">
              404
            </span>
            <span className="surface absolute inline-flex size-24 rotate-[-4deg] items-center justify-center rounded-[28px] shadow-float sm:size-28">
              <BookOpenText className="size-12 text-primary sm:size-16 short:sm:size-14" strokeWidth={1.4} aria-hidden="true" />
            </span>
          </div>
          <p className="mt-4 inline-flex items-center gap-2 rounded-full bg-paper px-4 py-1.5 text-xs font-bold tracking-[0.08em] text-ink uppercase ring-1 ring-line short:mt-3">
            <span className="size-2 rounded-full bg-danger" aria-hidden="true" /> Mã lỗi 404 · Không tìm thấy trang
          </p>
          <h1 className="mt-5 text-[1.75rem] leading-tight font-extrabold tracking-tight text-ink sm:text-5xl short:mt-3 short:sm:text-4xl">
            Trang bạn tìm có vẻ đã lạc hướng
          </h1>
          <p className="mt-3 max-w-2xl text-base text-ink-muted sm:text-lg short:mt-2 short:sm:text-base">
            Đường dẫn có thể đã thay đổi, bị xoá hoặc gõ chưa chính xác. Dữ liệu lớp học và tài liệu của bạn vẫn an toàn.
          </p>
          <div className="mt-8 flex w-full flex-col justify-center gap-3 sm:w-auto sm:flex-row short:mt-5">
            <Button to="/" size="lg">
              <Home className="size-5" strokeWidth={2} /> Về trang chủ
            </Button>
            <Button variant="secondary" size="lg" onClick={() => navigate(-1)}>
              <ArrowLeft className="size-5" strokeWidth={2} /> Quay lại trang trước
            </Button>
          </div>
        </Reveal>

        <Reveal variant="app" className="surface mt-10 w-full rounded-[28px] p-5 text-left md:p-7 short:mt-6 short:md:p-5">
          <p className="flex items-center gap-2 text-lg font-bold text-ink">
            <Compass className="size-5 text-primary" strokeWidth={2} /> Liên kết hữu ích cho bạn
          </p>
          <div className="mt-4 grid grid-cols-1 gap-2 md:mt-5 md:grid-cols-3 md:gap-3 short:md:mt-3">
            {LINKS.map((l) => (
              // One compact row per link so the whole 404 page fits a single screen
              <Link key={l.to} to={l.to} className="group flex items-center gap-3 rounded-2xl bg-[#f1f5f9] p-3 transition-colors hover:bg-primary-soft md:p-4">
                <span className="inline-flex size-11 shrink-0 items-center justify-center rounded-xl bg-paper text-primary">
                  <l.icon className="size-5" strokeWidth={1.75} />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block font-bold text-ink">{l.title}</span>
                  <span className="block text-xs font-bold text-primary">{l.path}</span>
                  <span className="mt-1 hidden text-sm text-ink-muted md:block short:md:hidden">{l.text}</span>
                </span>
                <ArrowRight className="size-5 shrink-0 text-ink-muted transition-transform group-hover:translate-x-1" strokeWidth={1.75} />
              </Link>
            ))}
          </div>
        </Reveal>
      </main>
      <footer className="border-t border-line px-5 py-5 text-center short:py-3 text-xs text-ink-muted">© {new Date().getFullYear()} EduScrib</footer>
    </div>
  )
}
