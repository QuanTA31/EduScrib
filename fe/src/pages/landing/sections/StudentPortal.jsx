import { BellRing, ChevronRight, CircleCheck, FileBarChart, ReceiptText, Star } from 'lucide-react'
import Container from '../../../components/ui/Container.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'

const FEED = [
  { icon: CircleCheck, tone: 'text-primary', label: 'Điểm danh có mặt:', text: 'Lớp A lúc 18:02 (đúng giờ)' },
  { icon: Star, tone: 'text-accent-strong', label: 'Kiểm tra 15 phút:', text: 'Đạt 9,5/10' },
  { icon: ReceiptText, tone: 'text-success', label: 'Học phí tháng 10:', text: 'Đã đóng đủ' },
]

const POINTS = [
  {
    icon: BellRing,
    tile: 'bg-primary-soft text-primary',
    title: 'Lịch học & thông báo',
    text: 'Học viên xem lịch, buổi bù, link phòng học và thêm lịch vào Google Calendar hoặc iPhone; nhận thông báo trong app khi có bài kiểm tra, tài liệu, điểm, phiếu học phí và báo cáo tháng mới.',
  },
  {
    icon: FileBarChart,
    tile: 'bg-accent-soft text-accent-strong',
    title: 'Báo cáo tháng & học phí rõ ràng',
    text: 'Chuyên cần, điểm trung bình, mức nắm vững từng phần kiến thức và nhận xét của giáo viên; phiếu học phí kèm mã VietQR.',
  },
]

export default function StudentPortal() {
  return (
    <section id="hoc-vien" className="scroll-mt-20 bg-app">
      <Container className="grid grid-cols-1 items-center gap-12 py-16 md:py-24 lg:grid-cols-2">
        <Reveal className="order-2 lg:order-1">
          <div className="surface mx-auto max-w-md rounded-[28px] p-5 shadow-float md:p-6">
            <p className="mb-4 inline-block rounded-full bg-amber-100 px-2.5 py-1 text-[11px] font-bold text-amber-800">Giao diện minh hoạ · dữ liệu mẫu</p>
            <div className="flex items-center justify-between text-xs font-semibold text-ink-muted">
              <span className="flex items-center gap-1.5 text-ink">
                <BellRing className="size-4 text-primary" strokeWidth={2} /> Cổng học viên EduScrib
              </span>
              <span>Phụ huynh xem chung</span>
            </div>
            <div className="mt-4 flex items-center gap-3 rounded-2xl bg-[#f1f5f9] p-3.5">
              <span className="inline-flex size-11 items-center justify-center rounded-full bg-primary-soft font-bold text-primary">HV</span>
              <div className="leading-tight">
                <p className="text-sm font-bold text-ink">Tên học viên</p>
                <p className="text-xs text-ink-muted">Lớp A · Lớp B</p>
              </div>
            </div>
            <ul className="mt-3 divide-y divide-line">
              {FEED.map((f) => (
                <li key={f.label} className="flex items-start gap-2.5 py-3 text-sm">
                  <f.icon className={`mt-0.5 size-4 shrink-0 ${f.tone}`} strokeWidth={2} />
                  <span>
                    <span className="font-bold text-ink">{f.label}</span> <span className="text-ink-muted">{f.text}</span>
                  </span>
                </li>
              ))}
            </ul>
            <p className="mt-2 flex items-center justify-center gap-1 text-sm font-bold text-primary">
              Xem bảng điểm & báo cáo tháng <ChevronRight className="size-4" strokeWidth={2} />
            </p>
          </div>
        </Reveal>
        <Reveal className="order-1 lg:order-2">
          <span className="inline-flex rounded-full bg-[#f3e8ff] px-3.5 py-1.5 text-xs font-bold tracking-[0.06em] text-[#7c3aed] uppercase">
            Gắn kết ba bên: thầy cô – trò – ba mẹ
          </span>
          <h2 className="mt-4 text-[1.75rem] leading-tight font-extrabold tracking-tight text-balance sm:text-4xl">
            Minh bạch kết quả học tập, phụ huynh an tâm
          </h2>
          <p className="mt-4 text-lg leading-relaxed text-ink-muted">
            Không có tài khoản phụ huynh riêng: ba mẹ đăng nhập chung tài khoản của con để theo dõi lịch học, điểm danh, điểm số và học phí.
          </p>
          <ul className="mt-7 flex flex-col gap-5">
            {POINTS.map((p) => (
              <li key={p.title} className="flex gap-4">
                <span className={`inline-flex size-11 shrink-0 items-center justify-center rounded-xl ${p.tile}`}>
                  <p.icon className="size-5" strokeWidth={1.75} aria-hidden="true" />
                </span>
                <span>
                  <span className="block font-bold text-ink">{p.title}</span>
                  <span className="mt-0.5 block text-sm leading-relaxed text-ink-muted">{p.text}</span>
                </span>
              </li>
            ))}
          </ul>
        </Reveal>
      </Container>
    </section>
  )
}
