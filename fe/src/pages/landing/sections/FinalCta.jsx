import Button from '../../../components/ui/Button.jsx'
import Container from '../../../components/ui/Container.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'

// Indigo call-to-action panel shared by the landing and pricing pages
export default function FinalCta({ title = 'Sẵn sàng đưa lớp học của bạn lên một nền tảng?', description }) {
  return (
    <section className="bg-app">
      <Container className="py-16 md:py-24">
        <Reveal>
          <div className="relative overflow-hidden rounded-[32px] bg-gradient-to-br from-primary via-[#4338ca] to-[#3b0f9e] px-6 py-14 text-center shadow-float md:px-12 md:py-20">
            <div className="pointer-events-none absolute -bottom-32 -left-24 size-96 rounded-full bg-[#a78bfa]/30 blur-[100px]" aria-hidden="true" />
            <div className="pointer-events-none absolute -top-32 -right-24 size-96 rounded-full bg-[#f0abfc]/20 blur-[100px]" aria-hidden="true" />
            <span className="relative inline-flex rounded-full bg-white/15 px-3.5 py-1 text-xs font-semibold text-white/90">
              Tạo lớp đầu tiên chỉ trong 2 phút
            </span>
            <h2 className="relative mx-auto mt-5 max-w-3xl text-[1.75rem] leading-tight font-extrabold tracking-tight text-balance text-white sm:text-4xl lg:text-5xl">
              {title}
            </h2>
            <p className="relative mx-auto mt-4 max-w-2xl text-base text-white/75 md:text-lg">
              {description ??
                'Gói miễn phí không giới hạn thời gian. Nâng cấp khi lớp học của bạn lớn hơn — học viên và phụ huynh luôn dùng miễn phí.'}
            </p>
            <div className="relative mt-8 flex flex-col justify-center gap-3 sm:flex-row">
              <Button to="/register" variant="light" size="lg">
                Bắt đầu dùng miễn phí
              </Button>
              <Button to="/bang-gia" variant="outline-dark" size="lg">
                Xem bảng giá
              </Button>
            </div>
          </div>
        </Reveal>
      </Container>
    </section>
  )
}
