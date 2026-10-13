import { useDeferredValue, useState } from 'react'
import { toast } from 'sonner'
import { CalendarPlus, Download, Inbox, Mail, Percent, Phone, Search, UserCheck, UserPlus } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../components/ui/Badge.jsx'
import StatCard from '../../components/ui/StatCard.jsx'
import Modal from '../../components/ui/Modal.jsx'
import { Card } from '../../components/ui/Card.jsx'
import { Field, Input, Select } from '../../components/ui/Field.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import { useClasses, useConvertLead, useLeadSummary, useLeads, useTeacherProfile, useUpdateLead } from '../../features/teacher/api.js'
import { errorMessage } from '../../lib/api.js'
import { downloadFile } from '../../lib/download.js'
import { LEAD_STATUS } from '../../lib/labels.js'
import { compactParams, dateTime } from '../../lib/format.js'

/** Turns an enquiry into a managed student (contact becomes the guardian), optionally enrolled in a class. */
function ConvertModal({ lead, onClose }) {
  const classes = useClasses()
  const convert = useConvertLead()
  const [classId, setClassId] = useState(lead.classId ?? '')
  const [studentName, setStudentName] = useState(lead.studentName ?? lead.contactName)
  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title="Thêm thành học viên"
      subtitle="Tạo hồ sơ học viên không tài khoản; người liên hệ được lưu làm phụ huynh. Đăng ký chuyển sang “Đã ghi danh”."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button
            variant="solid"
            disabled={!studentName.trim() || convert.isPending}
            onClick={() =>
              convert.mutate(
                { id: lead.id, classId: classId ? Number(classId) : null, studentName: studentName.trim() },
                {
                  onSuccess: () => (toast.success(`Đã thêm ${studentName.trim()} vào danh sách học viên`), onClose()),
                  onError: (e) => toast.error(errorMessage(e)),
                },
              )
            }
          >
            Thêm học viên
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        <Field label="Tên học viên" required>
          {(id) => <Input id={id} maxLength={100} value={studentName} onChange={(e) => setStudentName(e.target.value)} />}
        </Field>
        <Field label="Ghi danh vào lớp" hint="Để trống nếu chưa xếp lớp">
          {(id) => (
            <Select id={id} value={classId} onChange={(e) => setClassId(e.target.value)}>
              <option value="">— Chưa xếp lớp —</option>
              {classes.data
                ?.filter((c) => c.classStatus === 'ACTIVE' || c.classStatus === 'PAUSED')
                .map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.className}
                  </option>
                ))}
            </Select>
          )}
        </Field>
      </div>
    </Modal>
  )
}

function LeadStats() {
  const summary = useLeadSummary()
  const d = summary.data
  const value = (v) => (d ? v : '…')
  return (
    <div className="mb-6 grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
      <StatCard edge label="Tổng đăng ký" value={value(d?.total)} icon={Inbox} hint={d ? `+${d.newThisWeek} trong 7 ngày qua` : undefined} />
      <StatCard edge tone="info" label="Chưa liên hệ" value={value(d?.newLeads)} icon={CalendarPlus} hint={d ? `${d.contacted} đã liên hệ` : undefined} />
      <StatCard edge tone="success" label="Đã ghi danh" value={value(d?.enrolled)} icon={UserCheck} hint={d ? `${d.dropped} không học` : undefined} />
      <StatCard
        edge
        tone="accent"
        label="Tỉ lệ chuyển đổi"
        value={d ? `${d.conversionPercent}%` : '…'}
        icon={Percent}
        progress={d?.conversionPercent}
      />
    </div>
  )
}

export default function LeadsPage() {
  const [filters, setFilters] = useState({ q: '', classId: '', status: '' })
  const q = useDeferredValue(filters.q.trim())
  const params = compactParams({ ...filters, q })
  const leads = useLeads(params)
  const classes = useClasses()
  const profile = useTeacherProfile()
  const update = useUpdateLead()
  const [converting, setConverting] = useState(null)
  const set = (key) => (e) => setFilters((f) => ({ ...f, [key]: e.target.value }))
  const filtered = Object.keys(params).length > 0

  return (
    <>
      <PageHeader
        icon={UserPlus}
        eyebrow="Tuyển sinh"
        title="Đăng ký học & khách hàng tiềm năng"
        description="Phụ huynh/học viên để lại thông tin trên trang giới thiệu của bạn."
        actions={
          <>
            <Button
              variant="secondary"
              size="sm"
              onClick={() =>
                downloadFile('/teacher/leads/export', { params, fallbackName: 'dang-ky-hoc.xlsx' }).catch((e) => toast.error(e.message))
              }
            >
              <Download className="size-4" strokeWidth={1.75} /> Xuất Excel
            </Button>
            {profile.data && (
              <Button variant="secondary" size="sm" to={`/t/${profile.data.publicSlug}`} target="_blank">
                Xem trang giới thiệu
              </Button>
            )}
          </>
        }
      />
      <LeadStats />
      <div className="surface mb-5 grid grid-cols-1 gap-3 rounded-2xl p-3 sm:grid-cols-3">
        <Input icon={Search} type="search" value={filters.q} onChange={set('q')} placeholder="Tên, SĐT, email…" aria-label="Tìm đăng ký" />
        <Select value={filters.classId} onChange={set('classId')} aria-label="Lọc theo lớp quan tâm">
          <option value="">Mọi lớp</option>
          {classes.data?.map((c) => (
            <option key={c.id} value={c.id}>
              {c.className}
            </option>
          ))}
        </Select>
        <Select value={filters.status} onChange={set('status')} aria-label="Lọc theo trạng thái">
          <option value="">Mọi trạng thái</option>
          {Object.entries(LEAD_STATUS).map(([value, { label }]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </Select>
      </div>
      <QueryState query={leads}>
        {(list) =>
          list.length === 0 ? (
            <Card>
              <EmptyState
                icon={UserPlus}
                title={filtered ? 'Không có đăng ký phù hợp' : 'Chưa có đăng ký mới'}
                description={filtered ? 'Thử đổi từ khoá hoặc bộ lọc.' : 'Chia sẻ đường dẫn trang giới thiệu để nhận đăng ký học.'}
              />
            </Card>
          ) : (
            <RevealGroup className="grid grid-cols-1 gap-5 md:grid-cols-2">
              {list.map((lead) => (
                <RevealItem key={lead.id} variant="app">
                  <Card className="flex h-full flex-col">
                    <div className="flex items-start justify-between gap-3 border-b border-line px-5 py-4">
                      <div>
                        <p className="font-semibold">{lead.contactName}</p>
                        <p className="text-xs text-ink-muted">
                          {lead.studentName ? `Học viên: ${lead.studentName} · ` : ''}
                          {dateTime(lead.createdAt)}
                        </p>
                      </div>
                      <StatusBadge status={LEAD_STATUS[lead.status]} />
                    </div>
                    <div className="flex flex-1 flex-col gap-3 px-5 py-4 text-sm">
                      {lead.className && (
                        <p className="text-ink-muted">
                          Quan tâm lớp: <span className="text-ink">{lead.className}</span>
                        </p>
                      )}
                      {lead.message && <p className="rounded-2xl bg-[#f1f5f9] px-3 py-2">{lead.message}</p>}
                      <div className="flex flex-wrap gap-2">
                        {lead.phoneNumber && (
                          <Button variant="secondary" size="xs" href={`tel:${lead.phoneNumber}`}>
                            <Phone className="size-3.5" strokeWidth={1.5} /> {lead.phoneNumber}
                          </Button>
                        )}
                        {lead.email && (
                          <Button variant="secondary" size="xs" href={`mailto:${lead.email}`}>
                            <Mail className="size-3.5" strokeWidth={1.5} /> {lead.email}
                          </Button>
                        )}
                      </div>
                      <div className="mt-auto flex flex-col gap-2 sm:flex-row sm:items-center">
                        <Select
                          className="sm:flex-1"
                          aria-label="Trạng thái xử lý"
                          value={lead.status}
                          onChange={(e) =>
                            update.mutate(
                              { id: lead.id, status: e.target.value, teacherNote: lead.teacherNote },
                              { onSuccess: () => toast.success('Đã cập nhật') },
                            )
                          }
                        >
                          {Object.entries(LEAD_STATUS).map(([value, { label }]) => (
                            <option key={value} value={value}>
                              {label}
                            </option>
                          ))}
                        </Select>
                        {lead.convertedStudentId ? (
                          <Badge tone="success" className="self-start sm:self-auto">
                            <UserCheck className="size-3.5" strokeWidth={2} /> Đã thành học viên
                          </Badge>
                        ) : (
                          <Button variant="soft" size="sm" onClick={() => setConverting(lead)}>
                            <UserPlus className="size-4" strokeWidth={1.75} /> Thêm thành học viên
                          </Button>
                        )}
                      </div>
                    </div>
                  </Card>
                </RevealItem>
              ))}
            </RevealGroup>
          )
        }
      </QueryState>
      {converting && <ConvertModal lead={converting} onClose={() => setConverting(null)} />}
    </>
  )
}
