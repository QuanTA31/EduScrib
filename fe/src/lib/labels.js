// Vietnamese labels + badge tones for API enums (single place so every screen stays consistent)

export const CLASS_STATUS = {
  ACTIVE: { label: 'Đang mở', tone: 'success' },
  PAUSED: { label: 'Tạm dừng', tone: 'warning' },
  ENDED: { label: 'Đã kết thúc', tone: 'neutral' },
  CANCELLED: { label: 'Đã huỷ', tone: 'danger' },
}

export const SESSION_STATUS = {
  SCHEDULED: { label: 'Sắp diễn ra', tone: 'info' },
  COMPLETED: { label: 'Đã điểm danh', tone: 'success' },
  CANCELLED: { label: 'Đã huỷ', tone: 'danger' },
}

export const SESSION_TYPE = {
  REGULAR: 'Buổi thường',
  EXTRA: 'Buổi dạy thêm',
  MAKEUP: 'Buổi bù',
}

export const ATTENDANCE = {
  PRESENT: { label: 'Có mặt', short: 'Có', tone: 'success' },
  LATE: { label: 'Đi trễ', short: 'Trễ', tone: 'warning' },
  ABSENT_EXCUSED: { label: 'Vắng có phép', short: 'Phép', tone: 'info' },
  ABSENT_UNEXCUSED: { label: 'Vắng không phép', short: 'Vắng', tone: 'danger' },
}

// Grading period of a grade component ("kỳ chấm điểm")
export const GRADE_PERIOD_TYPES = {
  NONE: 'Không theo kỳ',
  DAY: 'Ngày',
  WEEK: 'Tuần',
  MONTH: 'Tháng',
  QUARTER: 'Quý',
  YEAR: 'Năm',
  COURSE: 'Chương trình học',
}

export const INVOICE_STATUS = {
  DRAFT: { label: 'Nháp', tone: 'neutral' },
  ISSUED: { label: 'Chưa đóng', tone: 'warning' },
  PARTIALLY_PAID: { label: 'Đóng một phần', tone: 'info' },
  PAID: { label: 'Đã đóng', tone: 'success' },
  VOID: { label: 'Đã huỷ', tone: 'neutral' },
}

export const invoiceBadge = (invoice) => (invoice.overdue ? { label: 'Quá hạn', tone: 'danger' } : INVOICE_STATUS[invoice.status])

export const PAYMENT_METHOD = {
  BANK_TRANSFER: 'Chuyển khoản',
  CASH: 'Tiền mặt',
  OTHER: 'Khác',
  PAYOS: 'PayOS',
}

// Methods a teacher can record by hand (PayOS payments are recorded automatically)
export const MANUAL_PAYMENT_METHODS = {
  BANK_TRANSFER: PAYMENT_METHOD.BANK_TRANSFER,
  CASH: PAYMENT_METHOD.CASH,
  OTHER: PAYMENT_METHOD.OTHER,
}

// How a plan payment was settled (subscription_payments.payment_method)
export const PLAN_PAYMENT_METHOD = {
  PAYMENT_GATEWAY: 'PayOS (tự động)',
  BANK_TRANSFER: 'Chuyển khoản',
  MANUAL_BY_ADMIN: 'Admin ghi tay',
}

// PayOS payment link states (result page)
export const CHECKOUT_STATUS = {
  PENDING: { label: 'Đang chờ thanh toán', tone: 'warning' },
  PAID: { label: 'Đã thanh toán', tone: 'success' },
  CANCELLED: { label: 'Đã huỷ', tone: 'neutral' },
  EXPIRED: { label: 'Hết hạn', tone: 'neutral' },
  NEEDS_REVIEW: { label: 'Cần kiểm tra', tone: 'danger' },
}

export const ENROLLMENT_STATUS = {
  ACTIVE: { label: 'Đang học', tone: 'success' },
  PAUSED: { label: 'Tạm nghỉ', tone: 'warning' },
  WITHDRAWN: { label: 'Đã nghỉ', tone: 'neutral' },
}

export const LOGIN_METHOD = {
  NONE: { label: 'Không tài khoản', tone: 'neutral' },
  USERNAME: { label: 'Tên đăng nhập', tone: 'info' },
  EMAIL: { label: 'Email / Google', tone: 'info' },
}

export const DISCOUNT_TYPE = {
  PERCENTAGE: 'Giảm theo %',
  FIXED_AMOUNT: 'Giảm số tiền',
  FREE_SESSIONS: 'Miễn phí số buổi',
}

export const SURCHARGE_TYPE = {
  PERCENTAGE: 'Tăng theo %',
  FIXED_AMOUNT: 'Tăng số tiền',
}

export const PACKAGE_STATUS = {
  ACTIVE: { label: 'Đang dùng', tone: 'success' },
  EXHAUSTED: { label: 'Đã dùng hết', tone: 'neutral' },
  EXPIRED: { label: 'Hết hạn', tone: 'warning' },
  CANCELLED: { label: 'Đã huỷ', tone: 'danger' },
}

export const LEAD_STATUS = {
  NEW: { label: 'Mới', tone: 'info' },
  CONTACTED: { label: 'Đã liên hệ', tone: 'warning' },
  ENROLLED: { label: 'Đã ghi danh', tone: 'success' },
  DROPPED: { label: 'Không học', tone: 'neutral' },
}

export const FEEDBACK_TYPE = {
  BUG_REPORT: 'Báo lỗi',
  FEATURE_REQUEST: 'Góp ý tính năng',
  QUESTION: 'Câu hỏi',
}

export const FEEDBACK_STATUS = {
  NEW: { label: 'Mới', tone: 'info' },
  IN_REVIEW: { label: 'Đang xem xét', tone: 'warning' },
  RESOLVED: { label: 'Đã xử lý', tone: 'success' },
  WONT_FIX: { label: 'Không xử lý', tone: 'neutral' },
}

export const JOIN_REQUEST_STATUS = {
  PENDING: { label: 'Chờ duyệt', tone: 'warning' },
  APPROVED: { label: 'Đã vào lớp', tone: 'success' },
  REJECTED: { label: 'Bị từ chối', tone: 'danger' },
  CANCELLED: { label: 'Đã huỷ', tone: 'neutral' },
}

export const ABSENCE_STATUS = {
  PENDING: { label: 'Chờ duyệt', tone: 'warning' },
  APPROVED: { label: 'Đã duyệt', tone: 'success' },
  REJECTED: { label: 'Từ chối', tone: 'danger' },
  CANCELLED: { label: 'Đã rút', tone: 'neutral' },
}

export const ROLE = {
  TEACHER: 'Giáo viên',
  STUDENT: 'Học viên',
  ADMIN: 'Quản trị',
}

export const PLAN_LIMITS = {
  MAX_ACTIVE_STUDENTS: 'Số học viên đang học',
  MAX_OPEN_CLASSES: 'Số lớp đang mở',
  MAX_STORAGE_BYTES: 'Dung lượng lưu trữ',
  MAX_RECEIPTS_PER_MONTH: 'Phiếu thu mỗi tháng',
  MAX_REPORT_TEMPLATES: 'Số mẫu báo cáo Excel',
  MAX_REPORT_TEMPLATE_BYTES: 'Dung lượng mỗi mẫu (byte)',
}

export const STORAGE_ADDON_STATUS = {
  ACTIVE: { label: 'Đang dùng', tone: 'success' },
  EXPIRED: { label: 'Hết hạn', tone: 'neutral' },
  CANCELLED: { label: 'Đã huỷ', tone: 'neutral' },
}

export const PLAN_FEATURES = {
  RECEIPT_WITHOUT_BRANDING: 'Phiếu thu không logo EduScrib',
  PAYMENT_REMINDER_EMAIL: 'Nhắc học phí qua email',
  TEACHER_PUBLIC_PAGE: 'Trang giới thiệu giáo viên',
  CUSTOM_GRADEBOOK: 'Bảng điểm tuỳ biến',
  PRIORITY_SUPPORT: 'Hỗ trợ ưu tiên',
}

// ----- tests (Module 3) -----
export const DIFFICULTY = { 1: 'Rất dễ', 2: 'Dễ', 3: 'Trung bình', 4: 'Khó', 5: 'Rất khó' }

export const TEST_STATUS = {
  DRAFT: { label: 'Nháp', tone: 'neutral' },
  PUBLISHED: { label: 'Đang mở', tone: 'success' },
  CLOSED: { label: 'Đã đóng', tone: 'warning' },
}

export const ATTEMPT_STATUS = {
  IN_PROGRESS: { label: 'Đang làm', tone: 'info' },
  SUBMITTED: { label: 'Đã nộp', tone: 'info' },
  GRADED: { label: 'Đã chấm', tone: 'success' },
  EXPIRED: { label: 'Hết giờ', tone: 'neutral' },
}

export const RESULT_VISIBILITY = {
  HIDDEN: 'Ẩn điểm (chỉ báo đã nộp)',
  SCORE_ONLY: 'Chỉ hiện điểm',
  SCORE_AND_ANSWERS: 'Hiện điểm và đáp án',
  AFTER_CLOSE: 'Hiện điểm ngay, đáp án sau khi đóng đề',
}

export const SCORE_POLICY = {
  HIGHEST: 'Lượt cao nhất',
  LATEST: 'Lượt làm gần nhất',
}
export const SCORE_POLICY_HINT = {
  HIGHEST: 'Lấy điểm lượt cao nhất',
  LATEST: 'Lấy điểm lượt làm gần nhất — lượt mới sẽ thay điểm cũ',
}

export const MASTERY_TONE = { Yếu: 'danger', 'Trung bình': 'warning', Tốt: 'success' }

// ----- reports -----
export const TEMPLATE_VALIDATION = {
  PENDING: { label: 'Đang kiểm tra', tone: 'neutral' },
  VALID: { label: 'Hợp lệ', tone: 'success' },
  INVALID: { label: 'Có lỗi', tone: 'danger' },
}

export const EXPORT_STATUS = {
  PENDING: { label: 'Đang chờ', tone: 'neutral' },
  RUNNING: { label: 'Đang xuất', tone: 'info' },
  SUCCEEDED: { label: 'Xong', tone: 'success' },
  FAILED: { label: 'Lỗi', tone: 'danger' },
}

// Palette of the public teacher page (class strings kept literal for Tailwind)
export const THEME_COLOR = {
  INDIGO: {
    label: 'Chàm',
    swatch: 'bg-primary',
    hero: 'from-primary via-[#5b4ef0] to-night',
    text: 'text-primary',
    soft: 'bg-primary-soft',
  },
  PURPLE: {
    label: 'Tím',
    swatch: 'bg-[#7c3aed]',
    hero: 'from-[#7c3aed] via-[#9333ea] to-night',
    text: 'text-[#7c3aed]',
    soft: 'bg-[#f3e8ff]',
  },
  TERRACOTTA: {
    label: 'Đất nung',
    swatch: 'bg-accent-strong',
    hero: 'from-accent via-accent-strong to-[#7c2d12]',
    text: 'text-accent-strong',
    soft: 'bg-accent-soft',
  },
  MIDNIGHT: {
    label: 'Đêm',
    swatch: 'bg-night',
    hero: 'from-night-700 via-night-800 to-night',
    text: 'text-night-700',
    soft: 'bg-lavender',
  },
}
