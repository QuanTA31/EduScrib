import Footer from '../../components/layout/Footer.jsx'
import MarketingHeader from '../../components/layout/MarketingHeader.jsx'
import Container from '../../components/ui/Container.jsx'
import Eyebrow from '../../components/ui/Eyebrow.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import PlanCards from '../../features/common/PlanCards.jsx'
import FinalCta from './sections/FinalCta.jsx'
import Hero from './sections/Hero.jsx'
import ModuleGrid from './sections/ModuleGrid.jsx'
import ProblemStatement from './sections/ProblemStatement.jsx'
import StudentPortal from './sections/StudentPortal.jsx'
import SubjectStrip from './sections/SubjectStrip.jsx'
import Testimonials from './sections/Testimonials.jsx'

function Pricing() {
  return (
    <section id="bang-gia" className="scroll-mt-20 bg-app">
      <Container className="py-16 md:py-24">
        <Reveal className="mx-auto mb-12 max-w-2xl text-center">
          <Eyebrow>Chi phí minh bạch</Eyebrow>
          <h2 className="mt-3 text-[1.75rem] leading-tight font-extrabold tracking-tight text-balance sm:text-4xl">
            Chọn gói phù hợp quy mô lớp học của bạn
          </h2>
          <p className="mt-3 text-ink-muted">Không phí ẩn, không thu phần trăm học phí. Đổi giá luôn được báo trước 1 tháng.</p>
        </Reveal>
        <PlanCards />
      </Container>
    </section>
  )
}

export default function LandingPage() {
  return (
    <>
      <MarketingHeader />
      <main>
        <Hero />
        <div id="tinh-nang" className="scroll-mt-20">
          <ProblemStatement />
          <SubjectStrip />
        </div>
        <ModuleGrid />
        <StudentPortal />
        <Testimonials />
        <Pricing />
        <FinalCta />
      </main>
      <Footer />
    </>
  )
}
