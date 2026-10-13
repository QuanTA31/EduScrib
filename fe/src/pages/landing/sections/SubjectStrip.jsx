import { Braces, FlaskConical, GraduationCap, Landmark, Languages, Sigma } from 'lucide-react'
import Container from '../../../components/ui/Container.jsx'
import Eyebrow from '../../../components/ui/Eyebrow.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../../components/ui/Reveal.jsx'

const SUBJECTS = [
  { name: 'Toán học', text: 'Đề theo phân vùng & độ khó, bảng điểm theo trọng số', icon: Sigma, tile: 'bg-primary-soft text-primary' },
  { name: 'Ngoại ngữ', text: 'IELTS, giao tiếp — lớp nhóm & 1 kèm 1', icon: Languages, tile: 'bg-[#f3e8ff] text-[#7c3aed]' },
  { name: 'KHTN', text: 'Lý – Hoá – Sinh, tài liệu quét từ sách giấy', icon: FlaskConical, tile: 'bg-accent-soft text-accent-strong' },
  { name: 'Khoa học xã hội', text: 'Văn, Sử, Địa — câu trắc nghiệm, tài liệu quét & báo cáo tháng', icon: Landmark, tile: 'bg-[#f1f5f9] text-ink' },
  { name: 'Lập trình & STEM', text: 'Lớp online kèm link phòng học từng buổi', icon: Braces, tile: 'bg-[#e0f2fe] text-info' },
  { name: 'Luyện thi', text: 'Vào 10, THPT — đề ngẫu nhiên theo độ khó, báo cáo tháng', icon: GraduationCap, tile: 'bg-[#ffe4e6] text-[#e11d48]' },
]

export default function SubjectStrip() {
  return (
    <section className="bg-app">
      <Container className="py-16 md:py-20">
        <Reveal className="flex flex-col gap-3 md:flex-row md:items-end md:justify-between">
          <div>
            <Eyebrow>Linh hoạt thích ứng</Eyebrow>
            <h2 className="mt-3 text-[1.75rem] leading-tight font-extrabold tracking-tight sm:text-4xl">Phù hợp mọi môn bạn đang dạy</h2>
          </div>
          <p className="max-w-md text-ink-muted">
            Dù bạn là gia sư 1 kèm 1 hay mở lớp nhóm, EduScrib có sẵn công cụ phù hợp — từ lớp 1 đến luyện thi đại học.
          </p>
        </Reveal>
        <RevealGroup className="mt-10 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6">
          {SUBJECTS.map((s) => (
            <RevealItem key={s.name} className="surface flex flex-col items-center rounded-3xl px-4 py-6 text-center">
              <span className={`inline-flex size-14 items-center justify-center rounded-full ${s.tile}`}>
                <s.icon className="size-6" strokeWidth={1.75} aria-hidden="true" />
              </span>
              <p className="mt-4 font-bold text-ink">{s.name}</p>
              <p className="mt-1 text-xs leading-relaxed text-ink-muted">{s.text}</p>
            </RevealItem>
          ))}
        </RevealGroup>
      </Container>
    </section>
  )
}
