import Avatar from '../../../components/ui/Avatar.jsx'
import Container from '../../../components/ui/Container.jsx'
import Eyebrow from '../../../components/ui/Eyebrow.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../../components/ui/Reveal.jsx'

// Placeholder quotes until real customer stories are collected
const STORIES = [
  {
    quote: 'Trước đây mỗi tối tôi mất cả tiếng nhắn tin nhắc học phí. Giờ phiếu học phí có sẵn mã VietQR để phụ huynh chuyển khoản, tôi chỉ việc soạn bài.',
    name: 'Giáo viên A',
    role: 'Gia sư · Ví dụ minh hoạ',
  },
  {
    quote: 'Báo cáo tháng cho tôi thấy rõ học viên còn yếu phần kiến thức nào. Phụ huynh xem báo cáo xong là tin tưởng hẳn.',
    name: 'Giáo viên B',
    role: 'Luyện thi · Ví dụ minh hoạ',
  },
  {
    quote: 'Các em tự xem lịch, làm bài và đóng học phí bằng mã QR. Tôi không còn phải giữ năm cái file Excel nữa.',
    name: 'Giáo viên C',
    role: 'Lớp nhóm · Ví dụ minh hoạ',
  },
]

export default function Testimonials() {
  return (
    <section id="khach-hang" className="bg-paper">
      <Container className="py-16 md:py-24">
        <Reveal className="mx-auto max-w-2xl text-center">
          <Eyebrow>Ví dụ minh hoạ</Eyebrow>
          <h2 className="mt-3 text-[1.75rem] leading-tight font-extrabold tracking-tight text-balance sm:text-4xl">
            Giáo viên có thể làm gì với EduScrib
          </h2>
          <p className="mt-3 text-sm font-semibold text-ink-muted">
            Các trích dẫn dưới đây là nội dung minh hoạ, không phải đánh giá của người dùng thật.
          </p>
        </Reveal>
        <RevealGroup className="-mx-5 mt-10 flex snap-x snap-mandatory scroll-px-5 gap-4 overflow-x-auto px-5 pb-2 sm:-mx-6 sm:scroll-px-6 sm:px-6 md:mx-0 md:mt-12 md:grid md:grid-cols-3 md:overflow-visible md:px-0 [scrollbar-width:none]">
          {STORIES.map((story) => (
            <RevealItem
              key={story.name}
              as="figure"
              className="surface flex w-[85%] shrink-0 snap-start flex-col justify-between rounded-3xl p-6 sm:w-[380px] md:w-auto md:p-7"
            >
              <blockquote className="text-base leading-relaxed text-ink italic">“{story.quote}”</blockquote>
              <figcaption className="mt-6 flex items-center gap-3">
                <Avatar name={story.name} />
                <span className="leading-tight">
                  <span className="block font-bold text-ink">{story.name}</span>
                  <span className="text-xs font-semibold text-ink-muted">{story.role}</span>
                </span>
              </figcaption>
            </RevealItem>
          ))}
        </RevealGroup>
      </Container>
    </section>
  )
}
