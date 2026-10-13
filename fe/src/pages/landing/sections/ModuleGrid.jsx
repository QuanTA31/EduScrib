import { Banknote, CalendarCheck, ClipboardCheck, FileScan, GraduationCap, RefreshCw } from 'lucide-react'
import Container from '../../../components/ui/Container.jsx'
import Eyebrow from '../../../components/ui/Eyebrow.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../../components/ui/Reveal.jsx'

function ModuleCard({ index, icon: Icon, title, text, children, className = '' }) {
  return (
    <RevealItem className={`surface flex flex-col rounded-3xl p-6 md:p-7 ${className}`}>
      <div className="flex items-center justify-between">
        <span className="rounded-full bg-primary-soft px-2.5 py-0.5 text-xs font-bold text-primary">Module {index}</span>
        <Icon className="size-6 text-primary" strokeWidth={1.6} aria-hidden="true" />
      </div>
      <h3 className="mt-5 text-xl leading-snug font-extrabold tracking-tight text-ink md:text-2xl">{title}</h3>
      <p className="mt-2 text-sm leading-relaxed text-ink-muted md:text-base">{text}</p>
      {children && <div className="mt-auto pt-6">{children}</div>}
    </RevealItem>
  )
}

function Footnote({ children }) {
  return <p className="rounded-2xl bg-[#f1f5f9] px-4 py-3 text-center text-xs font-bold text-primary">{children}</p>
}

export default function ModuleGrid() {
  return (
    <section id="module" className="scroll-mt-20 bg-paper">
      <Container className="py-16 md:py-24">
        <Reveal className="mx-auto max-w-3xl text-center">
          <Eyebrow>Kiến trúc hệ thống</Eyebrow>
          <h2 className="mt-3 text-[1.75rem] leading-tight font-extrabold tracking-tight text-balance sm:text-4xl">
            5 module trung tâm cho một lớp học tinh gọn
          </h2>
          <p className="mt-3 text-ink-muted">Mỗi module giải quyết trọn một nghiệp vụ, dữ liệu liên thông với nhau.</p>
        </Reveal>

        <RevealGroup className="mt-12 grid grid-cols-1 gap-5 md:grid-cols-6">
          <ModuleCard
            index="01"
            icon={CalendarCheck}
            className="md:col-span-3"
            title="Lớp học, lịch dạy & điểm danh"
            text="Tạo lớp kèm lịch tuần, cảnh báo trùng giờ giữa các lớp, điểm danh từng buổi và feed lịch iCal cho Google Calendar."
          >
            <div className="rounded-2xl bg-[#f1f5f9] p-4">
              <div className="flex justify-between text-xs font-semibold">
                <span className="text-ink">Toán 6A · Thứ 2, 4, 6 · 18:00</span>
                <span className="text-primary">Chuyên cần 94%</span>
              </div>
              <div className="mt-3 h-1.5 overflow-hidden rounded-full bg-primary-soft">
                <div className="h-full w-[94%] rounded-full bg-primary" />
              </div>
              <p className="mt-2 text-xs text-ink-muted">17/18 có mặt buổi gần nhất</p>
            </div>
          </ModuleCard>
          <ModuleCard
            index="02"
            icon={ClipboardCheck}
            className="md:col-span-3"
            title="Bài kiểm tra & ngân hàng đề"
            text="Câu hỏi trắc nghiệm 1 đáp án, xếp theo phân vùng kiến thức và độ khó; tạo đề chọn tay hoặc bốc ngẫu nhiên theo phân vùng × độ khó. Làm bài có hẹn giờ, tự lưu, chấm tự động khi nộp."
          >
            <div className="flex items-center gap-3 rounded-2xl bg-[#f1f5f9] p-4">
              <RefreshCw className="size-6 shrink-0 text-primary" strokeWidth={1.75} />
              <p className="text-xs text-ink">
                <span className="block font-bold">Làm bài bằng link + mã</span>
                <span className="text-ink-muted">Người chưa có tài khoản chỉ cần nhập tên để làm bài</span>
              </p>
            </div>
          </ModuleCard>
          <ModuleCard
            index="03"
            icon={FileScan}
            className="md:col-span-2"
            title="Kho tài liệu & quét OCR"
            text="Thư mục theo môn, tag, chia sẻ cho lớp; chụp tài liệu giấy và nhận dạng chữ ngay trên trình duyệt."
          >
            <Footnote>Tìm kiếm toàn văn trong tài liệu</Footnote>
          </ModuleCard>
          <ModuleCard
            index="04"
            icon={Banknote}
            className="md:col-span-2"
            title="Học phí & VietQR"
            text="Học phí theo tháng, theo buổi hoặc gói trả trước; giảm giá, phiếu thu PDF kèm mã VietQR và nhắc nợ qua email."
          >
            <Footnote>Tiền vào thẳng tài khoản của bạn</Footnote>
          </ModuleCard>
          <ModuleCard
            index="05"
            icon={GraduationCap}
            className="md:col-span-2"
            title="Bảng điểm & báo cáo"
            text="Đầu điểm, trọng số tuỳ biến, công bố từng đầu điểm; báo cáo tháng và xuất Excel theo mẫu của chính bạn."
          >
            <Footnote>Mức nắm vững theo từng phân vùng kiến thức</Footnote>
          </ModuleCard>
        </RevealGroup>
      </Container>
    </section>
  )
}
