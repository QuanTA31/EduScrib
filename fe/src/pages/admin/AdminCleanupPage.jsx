import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { FlaskConical, ScanSearch, UserX } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge from '../../components/ui/Badge.jsx'
import Modal from '../../components/ui/Modal.jsx'
import ConfirmDialog from '../../components/ui/ConfirmDialog.jsx'
import Tabs from '../../components/ui/Tabs.jsx'
import DeletionRequestsPanel from '../../features/admin/components/DeletionRequestsPanel.jsx'
import { Card, CardBody } from '../../components/ui/Card.jsx'
import { Checkbox } from '../../components/ui/Field.jsx'
import DataTable from '../../components/ui/DataTable.jsx'
import { EmptyState, QueryState, Skeleton, Spinner } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import {
  useApproveCleanup,
  useCleanupCases,
  useCleanupPreview,
  useKeepAccount,
  useRestoreAccount,
  useScanInactive,
} from '../../features/admin/api.js'
import { errorMessage } from '../../lib/api.js'
import { ROLE } from '../../lib/labels.js'
import { date } from '../../lib/format.js'

const STATUS = {
  FLAGGED: { label: 'Đã đánh dấu', tone: 'neutral' },
  WARNED: { label: 'Đã cảnh báo', tone: 'warning' },
  APPROVED: { label: 'Đã duyệt', tone: 'info' },
  SOFT_DELETED: { label: 'Đã xoá mềm', tone: 'danger' },
  PURGED: { label: 'Đã xoá hẳn', tone: 'neutral' },
  KEPT: { label: 'Giữ lại', tone: 'success' },
  RESTORED: { label: 'Đã khôi phục', tone: 'success' },
}
const fail = (e) => toast.error(errorMessage(e))

/** One group of the dry run: a heading with its count and the affected accounts (first 50). */
function PreviewGroup({ title, hint, rows, render }) {
  return (
    <section className="flex flex-col gap-2">
      <div className="flex items-baseline justify-between gap-3">
        <h3 className="text-sm font-bold text-ink">{title}</h3>
        <Badge tone={rows.length ? 'warning' : 'neutral'}>{rows.length}</Badge>
      </div>
      <p className="text-xs text-ink-muted">{hint}</p>
      {rows.length > 0 && (
        <ul className="flex flex-col gap-1.5">
          {rows.slice(0, 50).map((row) => (
            <li
              key={row.userId ?? row.id}
              className="flex flex-wrap items-center justify-between gap-2 rounded-2xl bg-[#f1f5f9] px-4 py-2.5 text-sm"
            >
              {render(row)}
            </li>
          ))}
          {rows.length > 50 && <li className="text-xs text-ink-muted">… và {rows.length - 50} tài khoản khác</li>}
        </ul>
      )}
    </section>
  )
}

/** Dry run of the cleanup job: shows what a scan / purge would do right now without changing anything. */
function CleanupPreviewModal({ open, onClose }) {
  const preview = useCleanupPreview(open)
  const account = (name, login, role) => (
    <span className="flex min-w-0 flex-col">
      <span className="font-medium text-ink">{name ?? '—'}</span>
      <span className="truncate text-xs text-ink-muted">
        {ROLE[role]} · {login}
      </span>
    </span>
  )
  return (
    <Modal
      open={open}
      onClose={onClose}
      size="lg"
      title="Chạy thử dọn tài khoản"
      subtitle="Xem trước việc job sẽ làm nếu chạy ngay bây giờ. Không có thay đổi nào được lưu."
      footer={
        <Button variant="secondary" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      <QueryState query={preview} skeleton={<Skeleton className="h-64" />}>
        {(p) => (
          <div className="flex flex-col gap-5">
            <PreviewGroup
              title="Sẽ đánh dấu không hoạt động"
              hint={`Không đăng nhập 12 tháng, chưa có hồ sơ. Lần quét này sẽ gửi cảnh báo cho ${p.wouldWarn} tài khoản (gồm cả tài khoản đã đánh dấu trước đó).`}
              rows={p.wouldFlag}
              render={(c) => (
                <>
                  {account(c.displayName, c.login, c.role)}
                  <span className="text-xs text-ink-muted">Từ {date(c.inactiveSince)}</span>
                </>
              )}
            />
            <PreviewGroup
              title="Đã hết hạn cảnh báo, chờ bạn duyệt"
              hint="Chỉ xoá mềm khi bạn bấm Duyệt xoá; job không tự xoá."
              rows={p.readyForApproval}
              render={(c) => (
                <>
                  {account(c.displayName, c.email ?? c.username, c.role)}
                  <span className="text-xs text-ink-muted">Cảnh báo {date(c.warningSentAt)}</span>
                </>
              )}
            />
            <PreviewGroup
              title="Sẽ xoá hẳn (ẩn danh) ở lần chạy tới"
              hint="Đã xoá mềm quá 30 ngày; vẫn khôi phục được cho tới khi job chạy (03:00 hằng ngày)."
              rows={p.wouldPurge}
              render={(c) => (
                <>
                  {account(c.displayName, c.email ?? c.username, c.role)}
                  <span className="text-xs text-ink-muted">Hạn {date(c.purgeAfter)}</span>
                </>
              )}
            />
          </div>
        )}
      </QueryState>
    </Modal>
  )
}

/** Confirms "Quét ngay" with a live dry-run summary (accounts to flag / warn); a failed preview does not block the scan. */
function ScanConfirmDialog({ open, onClose, onConfirm, pending }) {
  const preview = useCleanupPreview(open)
  let summary
  if (preview.isPending) {
    summary = (
      <span className="flex items-center gap-2">
        <Spinner /> Đang tính số tài khoản bị ảnh hưởng…
      </span>
    )
  } else if (preview.isError) {
    summary = 'Không tải được bản xem trước; bạn vẫn có thể quét.'
  } else {
    summary = `Sẽ đánh dấu ${preview.data.wouldFlag.length} tài khoản không hoạt động và gửi email cảnh báo ${preview.data.wouldWarn} tài khoản.`
  }
  return (
    <ConfirmDialog
      open={open}
      onClose={onClose}
      onConfirm={onConfirm}
      title="Quét tài khoản không hoạt động"
      description={summary}
      confirmLabel="Quét ngay"
      tone="primary"
      pending={pending}
    />
  )
}

/** Module Z: inactive accounts (12 months) → warning → admin approval after 30 days → soft delete → purge after 30 days. */
export default function AdminCleanupPage() {
  const [includeClosed, setIncludeClosed] = useState(false)
  const cases = useCleanupCases(includeClosed)
  const scan = useScanInactive()
  const approve = useApproveCleanup()
  const keep = useKeepAccount()
  const restore = useRestoreAccount()
  const [now] = useState(() => Date.now())
  const [previewing, setPreviewing] = useState(false)
  const [params, setParams] = useSearchParams()
  const tab = params.get('tab') === 'requests' ? 'requests' : 'inactive'
  const setTab = (value) => setParams(value === 'requests' ? { tab: 'requests' } : {}, { replace: true })
  const [scanning, setScanning] = useState(false)
  const [approving, setApproving] = useState(null)
  return (
    <>
      <PageHeader
        icon={UserX}
        eyebrow="Quản trị hệ thống"
        title="Dọn dẹp tài khoản"
        description="Tài khoản không hoạt động 12 tháng được cảnh báo; sau 30 ngày bạn duyệt xoá mềm, 30 ngày tiếp theo hệ thống ẩn danh dữ liệu đăng nhập. Người dùng đăng nhập lại là tự giữ tài khoản."
        actions={
          <>
            <Button variant="secondary" size="sm" onClick={() => setPreviewing(true)}>
              <FlaskConical className="size-4" strokeWidth={1.5} /> Chạy thử
            </Button>
            <Button variant="solid" size="sm" disabled={scan.isPending} onClick={() => setScanning(true)}>
              <ScanSearch className="size-4" strokeWidth={1.5} /> Quét ngay
            </Button>
          </>
        }
      />
      <Tabs
        className="mb-5"
        value={tab}
        onChange={setTab}
        tabs={[
          { value: 'inactive', label: 'Không hoạt động' },
          { value: 'requests', label: 'Yêu cầu xoá dữ liệu (NĐ 13)' },
        ]}
      />
      {tab === 'requests' ? (
        <Reveal variant="app">
          <DeletionRequestsPanel />
        </Reveal>
      ) : (
        <Reveal variant="app">
          <Card>
            <CardBody className="border-b border-line py-3">
              <Checkbox
                label="Hiện cả hồ sơ đã đóng (giữ lại, khôi phục, đã xoá hẳn)"
                checked={includeClosed}
                onChange={(e) => setIncludeClosed(e.target.checked)}
              />
            </CardBody>
            <QueryState query={cases}>
              {(list) => (
                <DataTable
                  rows={list}
                  mobileTitle={(c) => c.displayName ?? c.email}
                  empty={
                    <EmptyState
                      icon={UserX}
                      title="Không có tài khoản cần xử lý"
                      description="Không tính giáo viên đang dùng gói trả phí và học viên còn học ở lớp nào."
                    />
                  }
                  columns={[
                    {
                      key: 'user',
                      header: 'Tài khoản',
                      hideOnMobile: true,
                      render: (c) => (
                        <span className="flex flex-col">
                          <span className="font-medium">{c.displayName ?? '—'}</span>
                          <span className="text-xs text-ink-muted">{c.email ?? c.username}</span>
                        </span>
                      ),
                    },
                    { key: 'role', header: 'Vai trò', render: (c) => ROLE[c.role] },
                    { key: 'since', header: 'Không hoạt động từ', render: (c) => date(c.inactiveSince) },
                    {
                      key: 'status',
                      header: 'Trạng thái',
                      render: (c) => (
                        <span className="flex flex-col items-start gap-0.5">
                          <Badge tone={STATUS[c.status].tone}>{STATUS[c.status].label}</Badge>
                          <span className="text-xs text-ink-muted">
                            {c.status === 'WARNED' && `Duyệt được từ ${date(c.approvableFrom)}`}
                            {c.status === 'SOFT_DELETED' && `Xoá hẳn sau ${date(c.purgeAfter)}`}
                            {c.closingReason}
                          </span>
                        </span>
                      ),
                    },
                    {
                      key: 'actions',
                      header: '',
                      className: 'text-right',
                      render: (c) => (
                        <div className="flex flex-wrap justify-end gap-1">
                          {['FLAGGED', 'WARNED'].includes(c.status) && (
                            <Button variant="ghost" size="xs" onClick={() => keep.mutate({ id: c.id, reason: null }, { onError: fail })}>
                              Giữ lại
                            </Button>
                          )}
                          {c.status === 'WARNED' && (
                            <Button
                              variant="danger-ghost"
                              size="xs"
                              disabled={new Date(c.approvableFrom).getTime() > now}
                              onClick={() => setApproving(c)}
                            >
                              Duyệt xoá
                            </Button>
                          )}
                          {c.status === 'SOFT_DELETED' && (
                            <Button
                              variant="ghost"
                              size="xs"
                              onClick={() => restore.mutate(c.id, { onSuccess: () => toast.success('Đã khôi phục'), onError: fail })}
                            >
                              Khôi phục
                            </Button>
                          )}
                        </div>
                      ),
                    },
                  ]}
                />
              )}
            </QueryState>
          </Card>
        </Reveal>
      )}
      <CleanupPreviewModal open={previewing} onClose={() => setPreviewing(false)} />
      <ScanConfirmDialog
        open={scanning}
        pending={scan.isPending}
        onClose={() => setScanning(false)}
        onConfirm={() =>
          scan.mutate(null, {
            onSuccess: (r) => (toast.success(`Đánh dấu ${r.flagged}, gửi cảnh báo ${r.warned} tài khoản`), setScanning(false)),
            onError: fail,
          })
        }
      />
      <ConfirmDialog
        open={approving != null}
        onClose={() => setApproving(null)}
        title="Duyệt xoá tài khoản"
        description={`Xoá mềm tài khoản ${approving?.email ?? approving?.username ?? ''}? Có thể khôi phục trong 30 ngày.`}
        confirmLabel="Duyệt xoá"
        pending={approve.isPending}
        onConfirm={() =>
          approve.mutate(approving.id, {
            onSuccess: () => (toast.success('Đã xoá mềm tài khoản'), setApproving(null)),
            onError: fail,
          })
        }
      />
    </>
  )
}
