import { useState } from 'react'
import { ScrollText } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import AuditChanges from '../../components/ui/AuditChanges.jsx'
import { Card } from '../../components/ui/Card.jsx'
import { Select } from '../../components/ui/Field.jsx'
import DataTable from '../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useAdminAuditLogs } from '../../features/admin/api.js'
import { AUDIT_ACTION } from '../../lib/auditLabels.js'
import { dateTime } from '../../lib/format.js'

const ADMIN_ACTIONS = [
  'USER_LOCKED',
  'USER_UNLOCKED',
  'USER_FORCE_PASSWORD_CHANGE',
  'USER_SESSIONS_REVOKED',
  'USER_GOOGLE_UNLINKED',
  'USERS_EXPORTED',
  'ACCOUNT_SOFT_DELETED',
  'ACCOUNT_CLEANUP_KEPT',
  'ACCOUNT_RESTORED',
  'ACCOUNT_PURGED',
  'CLEANUP_SCAN_RUN',
  'DELETION_REQUEST_STARTED',
  'DELETION_REQUEST_REJECTED',
  'DELETION_REQUEST_COMPLETED',
  'PLAN_PRICE_SCHEDULED',
  'PLAN_LIMITS_CHANGED',
  'PLAN_FEATURES_CHANGED',
  'STORAGE_ADDON_SAVED',
  'STORAGE_ADDON_PAYMENT_CONFIRMED',
  'SUBSCRIPTION_PAYMENT_CONFIRMED',
  'SUBSCRIPTION_PAYMENT_REJECTED',
  'PAYOS_WEBHOOK_CONFIRMED',
  'FEEDBACK_UPDATED',
  'FEEDBACK_REPLIED',
  'FEEDBACK_MERGED',
  'PASSWORD_CHANGED',
  'PASSWORD_RESET',
  'TWO_FACTOR_ENABLED',
  'TWO_FACTOR_DISABLED',
]

/** Module Z: append-only log of the admin's own actions and system jobs (cannot be edited or deleted). */
export default function AdminAuditPage() {
  const [action, setAction] = useState('')
  const [page, setPage] = useState(0)
  const logs = useAdminAuditLogs({ action: action || undefined, page, size: 30 })
  return (
    <>
      <PageHeader
        icon={ScrollText}
        eyebrow="Quản trị hệ thống"
        title="Nhật ký quản trị"
        description="Mọi thao tác của quản trị viên và các job tự động (ai làm gì, lúc nào). Nhật ký chỉ ghi thêm, không sửa hay xoá được."
      />
      <Reveal variant="app">
        <Card>
          <div className="border-b border-line px-5 py-3.5">
            <Select value={action} onChange={(e) => (setAction(e.target.value), setPage(0))} aria-label="Lọc thao tác" className="sm:max-w-80">
              <option value="">Mọi thao tác</option>
              {ADMIN_ACTIONS.map((a) => (
                <option key={a} value={a}>
                  {AUDIT_ACTION[a]}
                </option>
              ))}
            </Select>
          </div>
          <QueryState query={logs}>
            {(result) => (
              <>
                <DataTable
                  rows={result.content}
                  mobileTitle={(l) => AUDIT_ACTION[l.action] ?? l.action}
                  empty={<EmptyState icon={ScrollText} title="Chưa có thao tác nào" />}
                  columns={[
                    { key: 'createdAt', header: 'Thời gian', render: (l) => <span className="whitespace-nowrap">{dateTime(l.createdAt)}</span> },
                    {
                      key: 'action',
                      header: 'Thao tác',
                      hideOnMobile: true,
                      render: (l) => <span className="font-semibold text-ink">{AUDIT_ACTION[l.action] ?? l.action}</span>,
                    },
                    { key: 'target', header: 'Đối tượng', render: (l) => l.targetName ?? `${l.entityTable} #${l.entityId}` },
                    { key: 'changes', header: 'Chi tiết', render: (l) => <AuditChanges oldValues={l.oldValues} newValues={l.newValues} /> },
                    { key: 'actor', header: 'Người làm', render: (l) => l.actorName },
                  ]}
                />
                {result.totalPages > 1 && (
                  <div className="flex items-center justify-between border-t border-line px-5 py-3 text-sm">
                    <span className="text-ink-muted">
                      Trang {result.page + 1}/{result.totalPages} · {result.totalElements} thao tác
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
    </>
  )
}
