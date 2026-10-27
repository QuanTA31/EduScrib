import {
  Banknote,
  BookOpenCheck,
  CalendarDays,
  ClipboardCheck,
  ClipboardList,
  CreditCard,
  FileBarChart,
  FileStack,
  GraduationCap,
  History,
  Home,
  KeyRound,
  Landmark,
  LayoutDashboard,
  Library,
  MessageSquare,
  Receipt,
  School,
  ScrollText,
  Settings,
  ShieldCheck,
  UserPlus,
  UserRound,
  Users,
  UserX,
  Wallet,
} from 'lucide-react'

// Sidebar groups per role (small uppercase group headings on the midnight sidebar)
export const PORTAL_LABEL = { TEACHER: 'Cổng giáo viên', STUDENT: 'Cổng học viên', ADMIN: 'Quản trị hệ thống' }

export const NAVIGATION = {
  TEACHER: [
    { heading: 'Tổng quan', items: [{ to: '/app', label: 'Bảng điều khiển', icon: LayoutDashboard, end: true }] },
    {
      heading: 'Lớp học',
      items: [
        { to: '/app/classes', label: 'Lớp học', icon: School },
        { to: '/app/schedule', label: 'Lịch dạy & điểm danh', icon: CalendarDays },
        { to: '/app/students', label: 'Học viên', icon: Users },
        { to: '/app/leads', label: 'Đăng ký học', icon: UserPlus },
      ],
    },
    {
      heading: 'Khảo thí',
      items: [
        { to: '/app/tests', label: 'Bài kiểm tra', icon: ClipboardCheck },
        { to: '/app/question-bank', label: 'Ngân hàng đề', icon: FileStack },
      ],
    },
    {
      heading: 'Học liệu & báo cáo',
      items: [
        { to: '/app/materials', label: 'Tài liệu', icon: Library },
        { to: '/app/reports', label: 'Báo cáo', icon: FileBarChart },
      ],
    },
    {
      heading: 'Tài chính',
      items: [
        { to: '/app/tuition', label: 'Học phí', icon: Banknote },
        { to: '/app/billing', label: 'Gói & thanh toán', icon: Wallet },
      ],
    },
    {
      heading: 'Tài khoản',
      items: [
        { to: '/app/settings', label: 'Cài đặt', icon: Settings },
        { to: '/app/history', label: 'Nhật ký thay đổi', icon: History },
        { to: '/app/feedback', label: 'Góp ý', icon: MessageSquare },
      ],
    },
  ],
  STUDENT: [
    { heading: 'Tổng quan', items: [{ to: '/learn', label: 'Tổng quan', short: 'Tổng quan', icon: Home, end: true }] },
    {
      heading: 'Học tập',
      items: [
        { to: '/learn/schedule', label: 'Lịch học', short: 'Lịch', icon: CalendarDays },
        { to: '/learn/tests', label: 'Bài kiểm tra', short: 'Kiểm tra', icon: ClipboardCheck },
        { to: '/learn/grades', label: 'Bảng điểm', short: 'Điểm', icon: GraduationCap },
        { to: '/learn/materials', label: 'Tài liệu', icon: Library },
        { to: '/learn/reports', label: 'Báo cáo tháng', icon: FileBarChart },
      ],
    },
    {
      heading: 'Tài chính',
      items: [{ to: '/learn/tuition', label: 'Học phí', short: 'Học phí', icon: CreditCard }],
    },
    {
      heading: 'Tài khoản',
      items: [
        { to: '/learn/join', label: 'Vào lớp mới', short: 'Vào lớp', icon: KeyRound },
        { to: '/learn/profile', label: 'Hồ sơ', icon: UserRound },
        { to: '/learn/feedback', label: 'Góp ý', icon: MessageSquare },
      ],
    },
  ],
  ADMIN: [
    { heading: 'Hệ thống', items: [{ to: '/admin', label: 'Tổng quan', icon: LayoutDashboard, end: true }] },
    {
      heading: 'Người dùng',
      items: [
        { to: '/admin/users', label: 'Người dùng', icon: Users },
        { to: '/admin/feedback', label: 'Góp ý & lỗi', icon: ClipboardList },
        { to: '/admin/cleanup', label: 'Dọn tài khoản', icon: UserX },
      ],
    },
    {
      heading: 'Gói & doanh thu',
      items: [
        { to: '/admin/plans', label: 'Gói & giá', icon: BookOpenCheck },
        { to: '/admin/payments', label: 'Thanh toán gói', icon: Receipt },
        { to: '/admin/payment-settings', label: 'Cài đặt thanh toán', icon: Landmark },
      ],
    },
    {
      heading: 'Bảo mật',
      items: [
        { to: '/admin/audit', label: 'Nhật ký quản trị', icon: ScrollText },
        { to: '/admin/security', label: 'Bảo mật', icon: ShieldCheck },
      ],
    },
  ],
}

// Bottom navigation for students on phones — select the 5 main items by route from NAVIGATION
const BOTTOM_NAV_ROUTES = ['/learn', '/learn/schedule', '/learn/tests', '/learn/grades', '/learn/tuition']
const studentItems = NAVIGATION.STUDENT.flatMap((group) => group.items)
export const STUDENT_BOTTOM_NAV = BOTTOM_NAV_ROUTES.map((to) => studentItems.find((item) => item.to === to))
