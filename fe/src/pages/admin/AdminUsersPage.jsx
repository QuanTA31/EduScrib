import { useState } from 'react'
import { toast } from 'sonner'
import { Download, Search, Users } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge from '../../components/ui/Badge.jsx'
import { Card } from '../../components/ui/Card.jsx'
import { Input, Select } from '../../components/ui/Field.jsx'
import DataTable from '../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useAdminPlans, useAdminUsers } from '../../features/admin/api.js'
import AdminUserDetailModal from '../../features/admin/components/AdminUserDetailModal.jsx'
import { downloadFile } from '../../lib/download.js'
import { ROLE } from '../../lib/labels.js'
import { date, dateTime } from '../../lib/format.js'

export default function AdminUsersPage() {
  const [role, setRole] = useState('')
  const [status, setStatus] = useState('')
  const [plan, setPlan] = useState('')
  const [keyword, setKeyword] = useState('')
  const [page, setPage] = useState(0)
  const filters = { role: role || undefined, status: status || undefined, plan: plan || undefined, keyword: keyword || undefined }
  const users = useAdminUsers({ ...filters, page, size: 20 })
  const plans = useAdminPlans()
  const [selectedId, setSelectedId] = useState(null)
  const exportExcel = () =>
    downloadFile('/admin/users/export', { params: filters, fallbackName: 'nguoi-dung.xlsx' }).catch((e) => toast.error(e.message))

  return (
    <>
      <PageHeader
        icon={Users}
        eyebrow="Quản trị hệ thống"
        title="Quản lý người dùng"
        description="Bấm vào một tài khoản để xem tổng quan và xử lý sự cố: khoá, buộc đổi mật khẩu, đăng xuất mọi thiết bị, gỡ Google. Tài khoản quản trị viên không thể bị khoá hay xoá."
        actions={
          <Button variant="secondary" size="sm" onClick={exportExcel}>
            <Download className="size-4" strokeWidth={1.75} /> Xuất Excel
          </Button>
        }
      />
      <Reveal variant="app">
        <Card>
          <div className="grid grid-cols-1 gap-3 border-b border-line px-5 py-3.5 sm:grid-cols-2 xl:grid-cols-4">
            <div className="relative">
              <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-muted" strokeWidth={1.5} />
              <Input
                value={keyword}
                onChange={(e) => (setKeyword(e.target.value), setPage(0))}
                placeholder="Tìm email / tên đăng nhập…"
                aria-label="Tìm người dùng"
                className="pl-9"
              />
            </div>
            <Select value={role} onChange={(e) => (setRole(e.target.value), setPage(0))} aria-label="Lọc vai trò">
              <option value="">Tất cả vai trò</option>
              <option value="TEACHER">Giáo viên</option>
              <option value="STUDENT">Học viên</option>
            </Select>
            <Select value={status} onChange={(e) => (setStatus(e.target.value), setPage(0))} aria-label="Lọc trạng thái">
              <option value="">Mọi trạng thái</option>
              <option value="ACTIVE">Đang hoạt động</option>
              <option value="LOCKED">Đã khoá</option>
              <option value="PENDING_ONBOARDING">Chưa hoàn tất đăng ký</option>
              <option value="DISABLED">Đã vô hiệu</option>
            </Select>
            <Select value={plan} onChange={(e) => (setPlan(e.target.value), setPage(0))} aria-label="Lọc theo gói">
              <option value="">Mọi gói</option>
              {plans.data?.map((p) => (
                <option key={p.planCode} value={p.planCode}>
                  Gói {p.planName}
                </option>
              ))}
            </Select>
          </div>
          <QueryState query={users}>
            {(result) => (
              <>
                <DataTable
                  rows={result.content}
                  onRowClick={(u) => setSelectedId(u.id)}
                  mobileTitle={(u) => u.displayName}
                  empty={<EmptyState title="Không tìm thấy người dùng" />}
                  columns={[
                    {
                      key: 'displayName',
                      header: 'Tên',
                      hideOnMobile: true,
                      render: (u) => <span className="font-medium">{u.displayName}</span>,
                    },
                    { key: 'role', header: 'Vai trò', render: (u) => <Badge tone="info">{ROLE[u.role]}</Badge> },
                    { key: 'login', header: 'Đăng nhập', render: (u) => u.email ?? (u.hasUsername ? 'Tên đăng nhập' : '—') },
                    { key: 'plan', header: 'Gói', render: (u) => u.planCode ?? '—' },
                    { key: 'createdAt', header: 'Tạo lúc', render: (u) => date(u.createdAt) },
                    { key: 'lastLoginAt', header: 'Đăng nhập cuối', render: (u) => dateTime(u.lastLoginAt) },
                    {
                      key: 'status',
                      header: 'Trạng thái',
                      render: (u) =>
                        u.accountStatus === 'LOCKED' ? (
                          <Badge tone="danger">Đã khoá</Badge>
                        ) : u.accountStatus === 'ACTIVE' ? (
                          <Badge tone="success">Hoạt động</Badge>
                        ) : (
                          <Badge>{u.accountStatus === 'DISABLED' ? 'Vô hiệu' : 'Chưa xong đăng ký'}</Badge>
                        ),
                    },
                    {
                      key: 'actions',
                      header: '',
                      className: 'text-right',
                      render: (u) => (
                        <Button variant="soft" size="xs" onClick={(e) => (e.stopPropagation(), setSelectedId(u.id))}>
                          Chi tiết
                        </Button>
                      ),
                    },
                  ]}
                />
                {result.totalPages > 1 && (
                  <div className="flex items-center justify-between border-t border-line px-5 py-3 text-sm">
                    <span className="text-ink-muted">
                      Trang {result.page + 1}/{result.totalPages} · {result.totalElements} người dùng
                    </span>
                    <div className="flex gap-2">
                      <Button variant="secondary" size="xs" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
                        Trước
                      </Button>
                      <Button variant="secondary" size="xs" disabled={page + 1 >= result.totalPages} onClick={() => setPage((p) => p + 1)}>
                        Sau
                      </Button>
                    </div>
                  </div>
                )}
              </>
            )}
          </QueryState>
        </Card>
      </Reveal>
      <AdminUserDetailModal userId={selectedId} onClose={() => setSelectedId(null)} />
    </>
  )
}
