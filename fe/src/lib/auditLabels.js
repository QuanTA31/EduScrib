// Labels for administration.audit_logs actions and their stored old/new values
import { ATTENDANCE, INVOICE_STATUS } from './labels.js'
import { money } from './format.js'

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
}
const HIDDEN = new Set(['caseId', 'gradeItemId', 'sourceStudentId'])
const TYPE = { PERCENTAGE: 'Theo %', FIXED_AMOUNT: 'Số tiền cố định', FREE_SESSIONS: 'Miễn phí buổi' }

/** Human-readable value of one stored field. */
function formatValue(key, value) {
  if (value == null || value === '') return '—'
  if (typeof value === 'boolean') return value ? 'Có' : 'Không'
  if (key === 'status') return ATTENDANCE[value]?.label ?? INVOICE_STATUS[value]?.label ?? value
  if (key === 'type') return TYPE[value] ?? value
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
