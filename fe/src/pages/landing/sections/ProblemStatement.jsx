import { CalendarX2, FileStack, Wallet, Zap } from 'lucide-react'
import Container from '../../../components/ui/Container.jsx'
import Eyebrow from '../../../components/ui/Eyebrow.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../../components/ui/Reveal.jsx'

const PROBLEMS = [
  {
    icon: CalendarX2,
    tile: 'bg-danger/10 text-danger',
    tag: 'Lịch & điểm danh thủ công',
    title: 'Mất 15 phút đầu giờ mỗi ca học',
    pain: 'Gọi tên từng học viên, ghi sổ dễ sót; lịch nhiều lớp chồng chéo, đổi buổi phải nhắn từng người.',
    fix: 'Lịch tuần tự cảnh báo trùng giờ, điểm danh một chạm từng buổi, học viên tự xem lịch và link phòng học.',
  },
  {
    icon: FileStack,
    tile: 'bg-primary-soft text-primary',
    tag: 'Đề & tài liệu rời rạc',
    title: 'Mỏi mắt soạn đề, chấm bài, tìm file',
    pain: 'Đề nằm trong Word, tài liệu trong Drive, điểm trong Excel — mỗi lần cần lại phải lục tìm.',
    fix: 'Ngân hàng câu hỏi theo phân vùng và độ khó, bốc đề ngẫu nhiên, chấm tự động; kho tài liệu có quét OCR.',
  },
  {
    icon: Wallet,
    tile: 'bg-accent-soft text-accent-strong',
    tag: 'Học phí & nhắc nợ',
    title: 'Tế nhị, nhầm lẫn và thất thoát',
    pain: 'Nhắn tin đòi học phí ngại ngùng; đối chiếu chuyển khoản không ghi rõ tên học viên rất mất thời gian.',
    fix: 'Phiếu học phí kèm mã VietQR đúng số tiền, nội dung; email nhắc trước và sau hạn thay bạn.',
  },
]

export default function ProblemStatement() {
  return (
    <section className="bg-paper">
      <Container className="py-16 md:py-24">
        <Reveal className="mx-auto max-w-3xl text-center">
          <Eyebrow>Giải phóng sức lao động giáo viên</Eyebrow>
          <h2 className="mt-3 text-[1.75rem] leading-tight font-extrabold tracking-tight text-balance sm:text-4xl">
            Bạn dạy học bằng đam mê, đừng để việc hành chính bào mòn năng lượng
          </h2>
          <p className="mt-3 text-ink-muted">Những việc lặp lại mỗi ngày — và cách EduScrib làm thay bạn.</p>
        </Reveal>
        <RevealGroup className="mt-12 grid grid-cols-1 gap-5 md:grid-cols-3">
          {PROBLEMS.map((p) => (
            <RevealItem key={p.title} className="surface flex flex-col rounded-3xl p-6">
              <span className={`inline-flex size-12 items-center justify-center rounded-2xl ${p.tile}`}>
                <p.icon className="size-6" strokeWidth={1.75} aria-hidden="true" />
              </span>
              <p className="mt-5 text-[11px] font-bold tracking-[0.06em] text-accent-strong uppercase">{p.tag}</p>
              <h3 className="mt-1 text-lg font-bold text-ink">{p.title}</h3>
              <p className="mt-2 text-sm leading-relaxed text-ink-muted">{p.pain}</p>
              <div className="mt-5 rounded-2xl bg-[#f1f5f9] p-4">
                <p className="flex items-center gap-1.5 text-sm font-bold text-primary">
                  <Zap className="size-4" strokeWidth={2} /> Giải pháp EduScrib
                </p>
                <p className="mt-1.5 text-sm leading-relaxed text-ink">{p.fix}</p>
              </div>
            </RevealItem>
          ))}
        </RevealGroup>
      </Container>
    </section>
  )
}
