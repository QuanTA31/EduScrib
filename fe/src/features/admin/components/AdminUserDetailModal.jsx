import { useState } from 'react'
import { toast } from 'sonner'
import { KeyRound, Lock, LockOpen, LogOut, Unlink } from 'lucide-react'
import Modal from '../../../components/ui/Modal.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import Button from '../../../components/ui/Button.jsx'
import ConfirmDialog from '../../../components/ui/ConfirmDialog.jsx'
import { QueryState, Skeleton } from '../../../components/ui/Feedback.jsx'
import { useAdminUserDetail, useForcePasswordChange, useLockUser, useRevokeSessions, useUnlinkGoogle } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { ROLE } from '../../../lib/labels.js'
import { date, dateTime, fileSize } from '../../../lib/format.js'

const STATUS = {
  ACTIVE: { label: 'Đang hoạt động', tone: 'success' },
  LOCKED: { label: 'Đã khoá', tone: 'danger' },
  PENDING_ONBOARDING: { label: 'Chưa hoàn tất đăng ký', tone: 'warning' },
  DISABLED: { label: 'Đã vô hiệu', tone: 'neutral' },
}
const fail = (e) => toast.error(errorMessage(e))

/** One label/value pair of the account summary. */
function Info({ label, children }) {
  return (
    <div className="rounded-2xl bg-[#f1f5f9] px-4 py-3">
      <dt className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">{label}</dt>
      <dd className="mt-1 text-sm font-semibold break-words text-ink">{children}</dd>
    </div>
  )
}

/** A troubleshooting action: what it does on the left, the button on the right (stacked on phones). */
function Action({ icon: Icon, title, description, children }) {
  return (
    <li className="flex flex-col gap-3 py-3.5 sm:flex-row sm:items-center sm:justify-between">
      <div className="flex gap-3">
        <span className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-primary-soft text-primary">
          <Icon className="size-4" strokeWidth={1.75} />
        </span>
        <div>
          <p className="text-sm font-semibold text-ink">{title}</p>
          <p className="text-xs text-ink-muted">{description}</p>
        </div>
      </div>
      <div className="shrink-0">{children}</div>
    </li>
  )
}

/**
 * Module Z: account overview for the single admin (login methods, sessions, usage — never attendance, tuition or
 * answers) plus the troubleshooting actions: force password change, sign out everywhere, unlink Google, lock.
 */
export default function AdminUserDetailModal({ userId, onClose }) {
  const detail = useAdminUserDetail(userId)
  const force = useForcePasswordChange()
  const revoke = useRevokeSessions()
  const unlink = useUnlinkGoogle()
  const lock = useLockUser()
  const name = detail.data?.displayName ?? ''
  // Pending confirmation: 'force' | 'unlink' | 'lock' (null = none)
  const [confirm, setConfirm] = useState(null)
  const closeConfirm = () => setConfirm(null)

  return (
    <Modal open={userId != null} onClose={onClose} size="lg" title="Chi tiết tài khoản" subtitle={name}>
      <QueryState query={detail} skeleton={<Skeleton className="h-80" />}>
        {(u) => {
          const locked = u.accountStatus === 'LOCKED'
          return (
            <div className="flex flex-col gap-5">
              <div className="flex flex-wrap items-center gap-2">
                <Badge tone="info">{ROLE[u.role]}</Badge>
                <Badge tone={STATUS[u.accountStatus]?.tone ?? 'neutral'}>{STATUS[u.accountStatus]?.label ?? u.accountStatus}</Badge>
                {u.mustChangePassword && <Badge tone="warning">Chờ đổi mật khẩu</Badge>}
              </div>
              <dl className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-3">
                <Info label="Email">{u.email ?? '—'}</Info>
                <Info label="Tên đăng nhập">{u.username ?? '—'}</Info>
                <Info label="Mật khẩu">{u.hasPassword ? 'Đã đặt' : 'Chưa có (chỉ Google)'}</Info>
                <Info label="Google">{u.googleEmail ? `${u.googleEmail} · từ ${date(u.googleLinkedAt)}` : 'Chưa liên kết'}</Info>
                <Info label="Phiên đang mở">{u.activeSessions}</Info>
                <Info label="Tạo lúc">{dateTime(u.createdAt)}</Info>
                <Info label="Đăng nhập cuối">{dateTime(u.lastLoginAt)}</Info>
                <Info label="Hoạt động cuối">{dateTime(u.lastActivityAt)}</Info>
                <Info label="Dung lượng tệp">
                  {fileSize(u.storageBytes)} · {u.fileCount} tệp
                </Info>
                {u.role === 'TEACHER' && (
                  <>
                    <Info label="Gói">
                      {u.planCode}
                      {u.planPeriodEnd && ` · hết hạn ${date(u.planPeriodEnd)}`}
                    </Info>
                    <Info label="Lớp học">{u.classCount}</Info>
                    <Info label="Học viên">{u.studentCount}</Info>
                  </>
                )}
              </dl>
              <section>
                <h3 className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">Xử lý sự cố</h3>
                <ul className="divide-y divide-line">
                  <Action
                    icon={KeyRound}
                    title="Buộc đổi mật khẩu"
                    description="Đăng xuất mọi thiết bị; lần đăng nhập sau phải đặt mật khẩu mới."
                  >
                    <Button
                      variant="secondary"
                      size="sm"
                      disabled={!u.hasPassword || u.mustChangePassword || force.isPending}
                      onClick={() => setConfirm('force')}
                    >
                      Buộc đổi
                    </Button>
                  </Action>
                  <Action
                    icon={LogOut}
                    title="Đăng xuất mọi thiết bị"
                    description="Thu hồi mọi phiên đăng nhập, không khoá tài khoản. Phiên đang mở hết hạn trong tối đa 15 phút."
                  >
                    <Button
                      variant="secondary"
                      size="sm"
                      disabled={u.activeSessions === 0 || revoke.isPending}
                      onClick={() =>
                        revoke.mutate(u.id, { onSuccess: (n) => toast.success(`Đã thu hồi ${n} phiên đăng nhập`), onError: fail })
                      }
                    >
                      Thu hồi phiên
                    </Button>
                  </Action>
                  <Action
                    icon={Unlink}
                    title="Gỡ liên kết Google"
                    description={
                      u.hasPassword
                        ? 'Dùng khi tài khoản Google bị lộ. Người dùng vẫn đăng nhập bằng mật khẩu.'
                        : 'Tài khoản chưa có mật khẩu: sau khi gỡ, người dùng đặt mật khẩu qua "Quên mật khẩu".'
                    }
                  >
                    <Button
                      variant="danger-ghost"
                      size="sm"
                      disabled={!u.googleEmail || unlink.isPending}
                      onClick={() => setConfirm('unlink')}
                    >
                      Gỡ Google
                    </Button>
                  </Action>
                  <Action
                    icon={locked ? LockOpen : Lock}
                    title={locked ? 'Mở khoá tài khoản' : 'Khoá tài khoản'}
                    description={locked ? 'Cho phép đăng nhập lại.' : 'Chặn đăng nhập và thu hồi mọi phiên.'}
                  >
                    <Button
                      variant={locked ? 'secondary' : 'danger-ghost'}
                      size="sm"
                      disabled={lock.isPending}
                      onClick={() => setConfirm('lock')}
                    >
                      {locked ? 'Mở khoá' : 'Khoá'}
                    </Button>
                  </Action>
                </ul>
              </section>
              <ConfirmDialog
                open={confirm === 'force'}
                onClose={closeConfirm}
                title="Buộc đổi mật khẩu"
                description={`Buộc ${name} đổi mật khẩu ở lần đăng nhập sau? Mọi thiết bị sẽ bị đăng xuất.`}
                confirmLabel="Buộc đổi"
                tone="primary"
                pending={force.isPending}
                onConfirm={() =>
                  force.mutate(u.id, { onSuccess: () => (toast.success('Đã yêu cầu đổi mật khẩu'), closeConfirm()), onError: fail })
                }
              />
              <ConfirmDialog
                open={confirm === 'unlink'}
                onClose={closeConfirm}
                title="Gỡ liên kết Google"
                description={`Gỡ liên kết Google (${u.googleEmail}) khỏi tài khoản ${name}?`}
                confirmLabel="Gỡ Google"
                pending={unlink.isPending}
                onConfirm={() =>
                  unlink.mutate(u.id, { onSuccess: () => (toast.success('Đã gỡ liên kết Google'), closeConfirm()), onError: fail })
                }
              />
              <ConfirmDialog
                open={confirm === 'lock'}
                onClose={closeConfirm}
                title={locked ? 'Mở khoá tài khoản' : 'Khoá tài khoản'}
                description={`${locked ? 'Mở khoá' : 'Khoá'} tài khoản ${name}?`}
                confirmLabel={locked ? 'Mở khoá' : 'Khoá'}
                tone={locked ? 'primary' : 'danger'}
                pending={lock.isPending}
                onConfirm={() =>
                  lock.mutate(
                    { id: u.id, locked: !locked },
                    {
                      onSuccess: () => (toast.success(locked ? 'Đã mở khoá' : 'Đã khoá tài khoản'), closeConfirm()),
                      onError: fail,
                    },
                  )
                }
              />
            </div>
          )
        }}
      </QueryState>
    </Modal>
  )
}
