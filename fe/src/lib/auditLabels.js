// Labels for platform.audit_logs actions and their stored old/new values
import { ATTENDANCE, INVOICE_STATUS, PLAN_FEATURES } from './labels.js'
import { fileSize, money } from './format.js'

export const AUDIT_ACTION = {
  ATTENDANCE_UPDATED: 'Sửa điểm danh',
  GRADE_SCORE_UPDATED: 'Sửa điểm',
  TEST_EXPORTED_TO_GRADEBOOK: 'Chuyển điểm bài kiểm tra vào bảng điểm',
  INVOICE_VOIDED: 'Huỷ phiếu học phí',
  PAYMENT_VOIDED: 'Huỷ khoản thu',
  TUITION_OVERRIDE_CHANGED: 'Đổi học phí riêng',
  DISCOUNT_ADDED: 'Thêm giảm học phí',
  SURCHARGE_ADDED: 'Thêm phụ thu',
  SESSION_ADJUSTMENT_ADDED: 'Thêm/bớt buổi',
  CLASS_DISCOUNT_ADDED: 'Thêm giảm giá cả lớp',
  CLASS_DISCOUNT_REMOVED: 'Xoá giảm giá cả lớp',
  STUDENTS_MERGED: 'Gộp hồ sơ học viên',
  STUDENT_PASSWORD_RESET: 'Đặt mật khẩu tạm cho học viên',
  SUBSCRIPTION_PAYMENT_CONFIRMED: 'Xác nhận thanh toán gói',
  SUBSCRIPTION_PAYMENT_REJECTED: 'Từ chối thanh toán gói',
  STORAGE_ADDON_PAYMENT_CONFIRMED: 'Kích hoạt dung lượng mua thêm',
  STORAGE_ADDON_SAVED: 'Cập nhật gói dung lượng',
  USER_LOCKED: 'Khoá tài khoản',
  USER_UNLOCKED: 'Mở khoá tài khoản',
  USER_FORCE_PASSWORD_CHANGE: 'Buộc đổi mật khẩu',
  USER_SESSIONS_REVOKED: 'Đăng xuất mọi thiết bị',
  USER_GOOGLE_UNLINKED: 'Gỡ liên kết Google',
  ACCOUNT_SOFT_DELETED: 'Xoá mềm tài khoản',
  ACCOUNT_CLEANUP_KEPT: 'Giữ lại tài khoản',
  ACCOUNT_RESTORED: 'Khôi phục tài khoản',
  ACCOUNT_PURGED: 'Xoá hẳn (ẩn danh) tài khoản',
  TWO_FACTOR_ENABLED: 'Bật xác thực 2 lớp',
  TWO_FACTOR_DISABLED: 'Tắt xác thực 2 lớp',
  PAYOS_CONNECTED: 'Kết nối PayOS',
  PAYOS_DISCONNECTED: 'Ngắt kết nối PayOS',
  PAYOS_PAYMENT_RECORDED: 'Tự ghi nhận thanh toán PayOS',
  PAYOS_PAYMENT_NEEDS_REVIEW: 'Thanh toán PayOS cần kiểm tra',
  PAYOS_WEBHOOK_CONFIRMED: 'Xác minh webhook PayOS',
  SYSTEM_PAYOS_CONNECTED: 'Kết nối PayOS hệ thống',
  SYSTEM_PAYOS_DISCONNECTED: 'Ngắt PayOS hệ thống',
  BILLING_ACCOUNT_UPDATED: 'Đổi tài khoản nhận tiền gói',
  BILLING_ACCOUNT_RESET: 'Xoá tài khoản nhận tiền gói (dùng cấu hình môi trường)',
  PLAN_PRICE_SCHEDULED: 'Đặt giá gói mới',
  PLAN_LIMITS_CHANGED: 'Đổi giới hạn gói',
  PLAN_FEATURES_CHANGED: 'Đổi tính năng gói',
  USERS_EXPORTED: 'Xuất danh sách người dùng',
  CLEANUP_SCAN_RUN: 'Quét tài khoản không hoạt động',
  FEEDBACK_UPDATED: 'Cập nhật góp ý',
  FEEDBACK_REPLIED: 'Trả lời góp ý',
  FEEDBACK_MERGED: 'Gộp góp ý trùng',
  PASSWORD_CHANGED: 'Đổi mật khẩu quản trị',
  PASSWORD_RESET: 'Đặt lại mật khẩu quản trị qua email',
  PASSWORD_RESET_BY_SERVER: 'Đặt lại mật khẩu quản trị trên máy chủ',
  DELETION_REQUEST_STARTED: 'Bắt đầu xử lý yêu cầu xoá dữ liệu',
  DELETION_REQUEST_REJECTED: 'Từ chối yêu cầu xoá dữ liệu',
  DELETION_REQUEST_COMPLETED: 'Hoàn tất yêu cầu xoá dữ liệu',
}

export const AUDIT_CATEGORY = {
  ATTENDANCE: { label: 'Điểm danh', tone: 'info' },
  GRADE: { label: 'Điểm', tone: 'primary' },
  TUITION: { label: 'Học phí', tone: 'warning' },
  STUDENT: { label: 'Học viên', tone: 'success' },
  ACCOUNT: { label: 'Gói', tone: 'neutral' },
  OTHER: { label: 'Khác', tone: 'neutral' },
}

const FIELD = {
  status: 'Trạng thái',
  score: 'Điểm',
  amount: 'Số tiền',
  reason: 'Lý do',
  count: 'Số buổi',
  unitAmount: 'Đơn giá',
  type: 'Loại',
  value: 'Giá trị',
  plan: 'Gói',
  renewal: 'Gia hạn',
  scores: 'Số điểm',
  sessions: 'Số phiên',
  googleEmail: 'Google',
  sourceName: 'Hồ sơ gộp',
  feeAmount: 'Học phí',
  feeModel: 'Cách tính',
  billingCycle: 'Chu kỳ',
  priceAmount: 'Giá',
  effectiveFrom: 'Áp dụng từ',
  features: 'Tính năng',
  rowCount: 'Số dòng',
  role: 'Vai trò',
  keyword: 'Từ khoá',
  flagged: 'Đánh dấu mới',
  warned: 'Đã gửi cảnh báo',
  duplicateOf: 'Gộp vào góp ý #',
  noteChanged: 'Đổi ghi chú',
  clientIdLast4: 'Client ID (4 số cuối)',
  accountNumberLast4: 'Số tài khoản (4 số cuối)',
  bankBin: 'Mã BIN ngân hàng',
  bankShortName: 'Ngân hàng',
  cancelledLinks: 'Link thanh toán đã huỷ',
  sameChannel: 'Cùng kênh thanh toán',
  fallback: 'Chuyển sang dùng',
  holderChanged: 'Đổi chủ tài khoản',
  source: 'Nguồn cấu hình',
  confirmed: 'Đã xác minh',
  webhookUrl: 'URL webhook',
  MAX_ACTIVE_STUDENTS: 'Học viên tối đa',
  MAX_OPEN_CLASSES: 'Lớp mở tối đa',
  MAX_STORAGE_BYTES: 'Dung lượng',
  MAX_RECEIPTS_PER_MONTH: 'Phiếu thu/tháng',
  MAX_REPORT_TEMPLATES: 'Mẫu báo cáo tối đa',
  MAX_REPORT_TEMPLATE_BYTES: 'Dung lượng mẫu báo cáo',
}
const HIDDEN = new Set(['caseId', 'gradeItemId', 'sourceStudentId'])
const TYPE = { PERCENTAGE: 'Theo %', FIXED_AMOUNT: 'Số tiền cố định', FREE_SESSIONS: 'Miễn phí buổi' }
const CYCLE = { MONTHLY: 'Tháng', YEARLY: 'Năm' }
const CONFIG_SOURCE = { DATABASE: 'Cấu hình trong app', ENVIRONMENT: 'Biến môi trường', NONE: 'Chưa cấu hình' }

/** Human-readable value of one stored field. */
function formatValue(key, value) {
  if (key.startsWith('MAX_')) {
    if (value == null) return 'Không giới hạn'
    if (typeof value === 'number' && (key === 'MAX_STORAGE_BYTES' || key === 'MAX_REPORT_TEMPLATE_BYTES')) return fileSize(value)
  }
  if (Array.isArray(value)) return value.length ? value.map((x) => PLAN_FEATURES[x] ?? x).join(', ') : '—'
  if (key === 'billingCycle' && CYCLE[value]) return CYCLE[value]
  if (key === 'effectiveFrom' && /^\d{4}-\d{2}-\d{2}$/.test(value)) return value.split('-').reverse().join('/')
  if (value == null || value === '') return '—'
  if (typeof value === 'boolean') return value ? 'Có' : 'Không'
  if (key === 'status') return ATTENDANCE[value]?.label ?? INVOICE_STATUS[value]?.label ?? value
  if (key === 'type') return TYPE[value] ?? value
  if ((key === 'source' || key === 'fallback') && CONFIG_SOURCE[value]) return CONFIG_SOURCE[value]
  if (/amount$/i.test(key) && typeof value === 'number') return money(value)
  if (key === 'score' && typeof value === 'number') return String(value).replace('.', ',')
  return String(value)
}

/** Field-by-field changes of an audit row: [{ key, label, before, after }] (hidden ids skipped). */
export function auditChanges(oldValues, newValues) {
  const keys = [...new Set([...Object.keys(oldValues ?? {}), ...Object.keys(newValues ?? {})])].filter((k) => !HIDDEN.has(k))
  return keys.map((key) => ({
    key,
    label: FIELD[key] ?? key,
    before: oldValues && key in oldValues ? formatValue(key, oldValues[key]) : null,
    after: newValues && key in newValues ? formatValue(key, newValues[key]) : null,
  }))
}
