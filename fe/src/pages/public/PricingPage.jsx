import { BadgeCheck, ChevronDown } from 'lucide-react'
import MarketingHeader from '../../components/layout/MarketingHeader.jsx'
import Footer from '../../components/layout/Footer.jsx'
import Container from '../../components/ui/Container.jsx'
import Eyebrow from '../../components/ui/Eyebrow.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import PlanCards from '../../features/common/PlanCards.jsx'
import FinalCta from '../landing/sections/FinalCta.jsx'

const PROMISES = ['Không cần thẻ thanh toán', 'Học viên dùng miễn phí', 'Báo trước 1 tháng khi đổi giá']

const FAQ = [
  {
    q: 'Tôi có thể đổi gói hoặc ngừng gia hạn bất kỳ lúc nào không?',
    a: 'Có. Gói trả phí có thời hạn theo kỳ bạn đã thanh toán; hết kỳ mà không gia hạn, tài khoản tự về gói miễn phí và dữ liệu vẫn được giữ nguyên.',
  },
  {
    q: 'Thanh toán mua gói bằng VietQR hoạt động thế nào?',
    a: 'Bạn chọn gói và kỳ hạn, hệ thống tạo mã VietQR kèm nội dung chuyển khoản. Sau khi quản trị viên xác nhận khoản chuyển, gói được kích hoạt và bạn nhận thông báo.',
  },
  {
    q: 'Khi giá gói thay đổi, tôi có bị tính giá mới ngay không?',
    a: 'Không. Mọi thay đổi giá được báo trước ít nhất 1 tháng; kỳ bạn đã trả vẫn giữ giá cũ đến hết hạn.',
  },
  {
    q: 'Hết dung lượng thì sao? Tôi có mua thêm được không?',
    a: 'Được. Bạn mua thêm +5, +10, +25 hoặc +50 GB dùng kèm bất kỳ gói nào. Với gói trả phí, dung lượng mua thêm tính theo số ngày còn lại của gói rồi gia hạn cùng kỳ gói; với gói miễn phí, dung lượng mua thêm có kỳ riêng theo tháng hoặc năm.',
  },
  {
    q: 'Học viên và phụ huynh có phải trả phí không?',
    a: 'Không. Chỉ giáo viên trả phí. Học viên xem lịch, làm bài, xem điểm và học phí miễn phí; phụ huynh dùng chung tài khoản của con.',
  },
  {
    q: 'EduScrib có thu phần trăm học phí của tôi không?',
    a: 'Không. Học viên chuyển khoản học phí thẳng vào tài khoản ngân hàng của bạn qua mã VietQR in trên phiếu thu.',
  },
]

export default function PricingPage() {
  return (
    <>
      <MarketingHeader />
      <main className="bg-app">
        <section className="bg-gradient-to-b from-lavender to-app">
          <Container className="pt-16 pb-12 text-center md:pt-24">
            <Reveal>
              <span className="inline-flex items-center gap-2 rounded-full bg-primary-soft px-3.5 py-1.5 text-xs font-bold tracking-[0.06em] text-primary uppercase">
                <BadgeCheck className="size-4" strokeWidth={2} /> Bảng giá minh bạch · không phí ẩn
              </span>
              <h1 className="mx-auto mt-5 max-w-3xl text-[2rem] leading-tight font-extrabold tracking-tight text-balance text-ink sm:text-5xl">
                Đầu tư thông minh cho hành trình giảng dạy chuyên nghiệp
              </h1>
              <p className="mx-auto mt-4 max-w-2xl text-lg text-ink-muted">
                Bắt đầu miễn phí, nâng cấp khi số lớp và học viên tăng lên. Không thu phần trăm học phí của bạn.
              </p>
              <ul className="mt-6 flex flex-wrap justify-center gap-x-6 gap-y-2 text-sm text-ink-muted">
                {PROMISES.map((p) => (
                  <li key={p} className="flex items-center gap-1.5">
                    <BadgeCheck className="size-4 text-primary" strokeWidth={2} /> {p}
                  </li>
                ))}
              </ul>
            </Reveal>
          </Container>
        </section>

        <Container className="pt-6 pb-16 md:pb-24">
          <PlanCards />
        </Container>

        <section className="bg-paper">
          <Container className="py-16 md:py-24">
            <Reveal className="text-center">
              <Eyebrow>Giải đáp thắc mắc</Eyebrow>
              <h2 className="mt-3 text-[1.75rem] font-extrabold tracking-tight sm:text-4xl">Câu hỏi thường gặp</h2>
            </Reveal>
            <RevealGroup className="mx-auto mt-10 flex max-w-3xl flex-col gap-3">
              {FAQ.map((item) => (
                <RevealItem key={item.q}>
                  <details className="group surface rounded-2xl px-5 py-1 md:px-6">
                    <summary className="flex min-h-14 cursor-pointer list-none items-center justify-between gap-4 font-semibold text-ink [&::-webkit-details-marker]:hidden">
                      {item.q}
                      <ChevronDown className="size-5 shrink-0 text-ink-muted transition-transform group-open:rotate-180" strokeWidth={1.75} />
                    </summary>
                    <p className="pb-5 text-sm leading-relaxed text-ink-muted">{item.a}</p>
                  </details>
                </RevealItem>
              ))}
            </RevealGroup>
          </Container>
        </section>

        <FinalCta title="Sẵn sàng nâng tầm lớp học cùng EduScrib?" />
      </main>
      <Footer />
    </>
  )
}
