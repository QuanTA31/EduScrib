import { Link } from 'react-router'
import Container from '../ui/Container.jsx'
import Logo from '../ui/Logo.jsx'
import { Reveal } from '../ui/Reveal.jsx'

const COLUMNS = [
  {
    title: 'Tính năng cốt lõi',
    links: [
      { label: 'Lớp học & lịch dạy', href: '/#module' },
      { label: 'Điểm danh từng buổi', href: '/#module' },
      { label: 'Bài kiểm tra & ngân hàng đề', href: '/#module' },
      { label: 'Kho tài liệu & quét OCR', href: '/#module' },
      { label: 'Học phí & VietQR', href: '/#module' },
    ],
  },
  {
    title: 'Học viên & phụ huynh',
    links: [
      { label: 'Cổng học viên', href: '/#hoc-vien' },
      { label: 'Tra cứu học phí', href: '/#hoc-vien' },
      { label: 'Báo cáo tháng', href: '/#hoc-vien' },
      { label: 'Làm bài bằng link + mã', href: '/#tinh-nang' },
    ],
  },
  {
    title: 'Tài khoản',
    links: [
      { label: 'Bảng giá', to: '/bang-gia' },
      { label: 'Đăng nhập', to: '/login' },
      { label: 'Tạo tài khoản', to: '/register' },
      { label: 'Quên mật khẩu', to: '/forgot-password' },
    ],
  },
]

export default function Footer() {
  return (
    <footer className="border-t border-line bg-paper">
      <Container className="pt-14 pb-8 md:pt-16">
        <Reveal className="grid grid-cols-1 gap-10 sm:grid-cols-2 lg:grid-cols-[1.3fr_1fr_1fr_1fr]">
          <div className="max-w-xs">
            <Logo />
            <p className="mt-4 text-sm leading-relaxed text-ink-muted">
              Nền tảng giảng dạy all-in-one cho giáo viên và gia sư tự do: lớp học, lịch dạy, bài kiểm tra, bảng điểm và học phí trên
              một web app.
            </p>
          </div>
          {COLUMNS.map((column) => (
            <div key={column.title}>
              <p className="text-base font-bold text-ink">{column.title}</p>
              <ul className="mt-3 space-y-0.5">
                {column.links.map((link) => (
                  <li key={link.label}>
                    {link.to ? (
                      <Link to={link.to} className="inline-flex min-h-10 items-center text-sm text-ink-muted transition-colors hover:text-primary">
                        {link.label}
                      </Link>
                    ) : (
                      <a href={link.href} className="inline-flex min-h-10 items-center text-sm text-ink-muted transition-colors hover:text-primary">
                        {link.label}
                      </a>
                    )}
                  </li>
                ))}
              </ul>
            </div>
          ))}
        </Reveal>
        <div className="mt-12 flex flex-col gap-2 border-t border-line pt-6 text-xs text-ink-muted sm:flex-row sm:items-center sm:justify-between">
          <p>© {new Date().getFullYear()} EduScrib. Học viên dùng miễn phí — chỉ giáo viên trả phí.</p>
          <p>Thanh toán học phí qua VietQR · Tiền vào thẳng tài khoản giáo viên</p>
        </div>
      </Container>
    </footer>
  )
}
