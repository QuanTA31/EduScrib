import { useState } from 'react'
import { History } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Badge from '../../components/ui/Badge.jsx'
import Button from '../../components/ui/Button.jsx'
import Tabs from '../../components/ui/Tabs.jsx'
import AuditChanges from '../../components/ui/AuditChanges.jsx'
import { Card } from '../../components/ui/Card.jsx'
import { Select } from '../../components/ui/Field.jsx'
import DataTable from '../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useClasses } from '../../features/teacher/api.js'
import { useTeacherAuditLogs } from '../../features/teacher/auditApi.js'
import { AUDIT_ACTION, AUDIT_CATEGORY } from '../../lib/auditLabels.js'
import { dateTime } from '../../lib/format.js'

const CATEGORY_TABS = [
  { value: '', label: 'Tất cả' },
  { value: 'ATTENDANCE', label: 'Điểm danh' },
  { value: 'GRADE', label: 'Điểm' },
  { value: 'TUITION', label: 'Học phí' },
  { value: 'STUDENT', label: 'Học viên' },
  { value: 'ACCOUNT', label: 'Gói' },
]

/** Module A: append-only history of changes to money, attendance, grades and student records (who, when, old → new). */
export default function AuditLogPage() {
  const [category, setCategory] = useState('')
  const [classId, setClassId] = useState('')
  const [page, setPage] = useState(0)
  const classes = useClasses()
  const logs = useTeacherAuditLogs({ category: category || undefined, classId: classId || undefined, page, size: 30 })

  return (
    <>
      <PageHeader
        icon={History}
        eyebrow="Tài khoản"
        title="Nhật ký thay đổi"
        description="Mọi lần sửa điểm danh, điểm, học phí và hồ sơ học viên đều được ghi lại (ai, lúc nào, giá trị cũ → mới). Nhật ký không sửa hay xoá được."
      />
      <Reveal variant="app">
        <Card>
          <div className="flex flex-col gap-3 border-b border-line px-5 py-3.5 lg:flex-row lg:items-center lg:justify-between">
            <Tabs tabs={CATEGORY_TABS} value={category} onChange={(v) => (setCategory(v), setPage(0))} />
            <Select
              value={classId}
              onChange={(e) => (setClassId(e.target.value), setPage(0))}
              aria-label="Lọc theo lớp"
              className="lg:max-w-64"
            >
              <option value="">Mọi lớp</option>
              {classes.data?.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.className}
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
                  empty={
                    <EmptyState
                      icon={History}
                      title="Chưa có thay đổi nào"
                      description="Khi bạn sửa điểm danh, điểm hoặc học phí đã ghi, thay đổi sẽ hiện ở đây."
                    />
                  }
                  columns={[
                    { key: 'createdAt', header: 'Thời gian', render: (l) => <span className="whitespace-nowrap">{dateTime(l.createdAt)}</span> },
                    {
                      key: 'action',
                      header: 'Thay đổi',
                      hideOnMobile: true,
                      render: (l) => (
                        <span className="flex flex-col items-start gap-1">
                          <span className="font-semibold text-ink">{AUDIT_ACTION[l.action] ?? l.action}</span>
                          <Badge tone={AUDIT_CATEGORY[l.category]?.tone}>{AUDIT_CATEGORY[l.category]?.label ?? l.category}</Badge>
                        </span>
                      ),
                    },
                    {
                      key: 'context',
                      header: 'Lớp · học viên',
                      render: (l) => (
                        <span className="flex flex-col">
                          <span className="font-medium text-ink">{[l.className, l.studentName].filter(Boolean).join(' · ') || '—'}</span>
                          {l.subject && <span className="text-xs text-ink-muted">{l.subject}</span>}
                        </span>
                      ),
                    },
                    { key: 'changes', header: 'Chi tiết', render: (l) => <AuditChanges oldValues={l.oldValues} newValues={l.newValues} /> },
                    { key: 'actor', header: 'Người làm', render: (l) => l.actorName },
                  ]}
                />
                {result.totalPages > 1 && (
                  <div className="flex items-center justify-between border-t border-line px-5 py-3 text-sm">
                    <span className="text-ink-muted">
                      Trang {result.page + 1}/{result.totalPages} · {result.totalElements} thay đổi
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
