import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { toast } from 'sonner'
import {
  ChevronLeft,
  ChevronRight,
  Download,
  Eye,
  FileArchive,
  FileBarChart,
  FileDown,
  FileSpreadsheet,
  RefreshCw,
  Send,
  Trash2,
  Upload,
} from 'lucide-react'
import PageHeader from '../../../components/ui/PageHeader.jsx'
import Tabs from '../../../components/ui/Tabs.jsx'
import Button from '../../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../../components/ui/Badge.jsx'
import Modal from '../../../components/ui/Modal.jsx'
import ConfirmDialog from '../../../components/ui/ConfirmDialog.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Field, Input, Select, Textarea } from '../../../components/ui/Field.jsx'
import DataTable from '../../../components/ui/DataTable.jsx'
import { EmptyState, QueryState, SkeletonRows } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import MonthlyReportView from '../../../features/reports/MonthlyReportView.jsx'
import SheetPreview from '../../../components/ui/SheetPreview.jsx'
import GradeComponentPicker from '../../../features/teacher/components/GradeComponentPicker.jsx'
import { usePreviewReport } from '../../../features/teacher/reportPreviewApi.js'
import {
  useClasses,
  useDeleteTemplate,
  useExportReport,
  useGenerateMonthly,
  useMonthlyComment,
  useMonthlyReport,
  useMonthlyReports,
  usePublishMonthly,
  useRegenerateMonthly,
  useReportExports,
  useReportGuide,
  useReportTemplates,
  useTests,
  useUnpublishMonthly,
  useUploadTemplate,
} from '../../../features/teacher/api.js'
import { errorMessage } from '../../../lib/api.js'
import { downloadFile } from '../../../lib/download.js'
import { EXPORT_STATUS, TEMPLATE_VALIDATION } from '../../../lib/labels.js'
import { dateTime, fileSize, isoDate, points } from '../../../lib/format.js'

const TABS = [
  { value: 'monthly', label: 'Báo cáo tháng', icon: FileBarChart },
  { value: 'excel', label: 'Mẫu Excel của tôi', icon: FileSpreadsheet },
]
const fail = (e) => toast.error(errorMessage(e))
const pdf = (url) => downloadFile(url, { open: true }).catch((e) => toast.error(e.message))
/** Monthly reports are written after the month ends: default to the previous month. */
const lastMonth = () => {
  const d = new Date()
  d.setDate(1)
  d.setMonth(d.getMonth() - 1)
  return isoDate(d).slice(0, 7)
}

// ----- monthly reports -----

/**
 * One monthly report. `ids` is the order shown in the table so the teacher can write comments student by student;
 * the modal is remounted per report (key) so an unsaved comment never leaks to another student.
 */
function MonthlyReportModal({ reportId, ids, onNavigate, onClose }) {
  const report = useMonthlyReport(reportId)
  const saveComment = useMonthlyComment()
  const regenerate = useRegenerateMonthly()
  const publish = usePublishMonthly()
  const unpublish = useUnpublishMonthly()
  const [comment, setComment] = useState(null)
  const [pendingLeave, setPendingLeave] = useState(null)
  const r = report.data
  const value = comment ?? r?.teacherComment ?? ''
  const dirty = !!r && !r.publishedAt && comment != null && comment !== (r.teacherComment ?? '')
  const index = ids.indexOf(reportId)
  const prevId = index > 0 ? ids[index - 1] : null
  const nextId = index >= 0 && index < ids.length - 1 ? ids[index + 1] : null
  // Runs the action now, or after the teacher agrees to drop the unsaved comment
  const leave = (action) => (dirty ? setPendingLeave(() => action) : action())
  const saveAndNext = () => {
    if (comment == null) return onNavigate(nextId)
    saveComment.mutate({ id: r.id, teacherComment: value }, { onSuccess: () => onNavigate(nextId), onError: fail })
  }
  return (
    <>
      <Modal
        open
        onClose={() => leave(onClose)}
        size="lg"
        title={r ? `${r.studentName} · tháng ${r.month.slice(5, 7)}/${r.month.slice(0, 4)}` : 'Báo cáo tháng'}
        subtitle={
          r ? `${r.className} · ${r.publishedAt ? `đã gửi ${dateTime(r.publishedAt)}` : 'bản nháp, học viên chưa thấy'}` : undefined
        }
        footer={
          r && (
            <div className="flex w-full flex-wrap items-center justify-end gap-2">
              <Button variant="ghost" className="md:mr-auto" onClick={() => pdf(`/teacher/monthly-reports/${r.id}/pdf`)}>
                <FileDown className="size-4" strokeWidth={1.5} /> PDF
              </Button>
              {prevId && (
                <Button variant="ghost" onClick={() => leave(() => onNavigate(prevId))}>
                  <ChevronLeft className="size-4" strokeWidth={1.5} /> Em trước
                </Button>
              )}
              {nextId && (
                <Button variant="ghost" onClick={() => leave(() => onNavigate(nextId))}>
                  Em sau <ChevronRight className="size-4" strokeWidth={1.5} />
                </Button>
              )}
              {r.publishedAt ? (
                <Button
                  variant="secondary"
                  onClick={() => unpublish.mutate(r.id, { onSuccess: () => toast.success('Đã thu hồi báo cáo'), onError: fail })}
                >
                  Thu hồi
                </Button>
              ) : (
                <>
                  <Button
                    variant="secondary"
                    onClick={() =>
                      regenerate.mutate(r.id, { onSuccess: () => toast.success('Đã cập nhật số liệu mới nhất'), onError: fail })
                    }
                  >
                    <RefreshCw className="size-4" strokeWidth={1.5} /> Cập nhật số liệu
                  </Button>
                  <Button
                    variant="solid"
                    onClick={() =>
                      saveComment.mutate(
                        { id: r.id, teacherComment: value },
                        {
                          onSuccess: () =>
                            publish.mutate([r.id], { onSuccess: () => toast.success('Đã gửi báo cáo cho học viên'), onError: fail }),
                          onError: fail,
                        },
                      )
                    }
                  >
                    <Send className="size-4" strokeWidth={1.5} /> Lưu & gửi
                  </Button>
                  {nextId && (
                    <Button variant="soft" disabled={saveComment.isPending} onClick={saveAndNext}>
                      Lưu & sang em tiếp theo
                    </Button>
                  )}
                </>
              )}
            </div>
          )
        }
      >
        {!r ? (
          <SkeletonRows />
        ) : (
          <div className="flex flex-col gap-5">
            {!r.publishedAt && (
              <Field label="Nhận xét của giáo viên" hint="Chuyên cần, tiến bộ, điều cần cố gắng — phụ huynh đọc cùng học viên">
                {(id) => (
                  <>
                    <Textarea id={id} rows={4} value={value} onChange={(e) => setComment(e.target.value)} />
                    <Button
                      variant="secondary"
                      size="sm"
                      className="mt-2 self-start"
                      disabled={saveComment.isPending || comment == null}
                      onClick={() =>
                        saveComment.mutate(
                          { id: r.id, teacherComment: value },
                          { onSuccess: () => (toast.success('Đã lưu nhận xét'), setComment(null)), onError: fail },
                        )
                      }
                    >
                      Lưu nhận xét
                    </Button>
                  </>
                )}
              </Field>
            )}
            <MonthlyReportView report={{ ...r, teacherComment: r.publishedAt ? r.teacherComment : null }} />
          </div>
        )}
      </Modal>
      <ConfirmDialog
        open={!!pendingLeave}
        onClose={() => setPendingLeave(null)}
        onConfirm={() => {
          const action = pendingLeave
          setPendingLeave(null)
          action()
        }}
        title="Bỏ nhận xét chưa lưu?"
        description="Nhận xét bạn vừa viết chưa được lưu và sẽ mất nếu rời khỏi báo cáo này."
        confirmLabel="Bỏ thay đổi"
        cancelLabel="Tiếp tục viết"
      />
    </>
  )
}

function MonthlyTab() {
  const classes = useClasses()
  const [classId, setClassId] = useState('')
  const [month, setMonth] = useState(lastMonth)
  const effectiveClass = classId || classes.data?.[0]?.id
  const reports = useMonthlyReports(effectiveClass, `${month}-01`)
  const generate = useGenerateMonthly()
  const publish = usePublishMonthly()
  const [open, setOpen] = useState(null)
  const [confirmSend, setConfirmSend] = useState(false)
  const [zipping, setZipping] = useState(false)
  const drafts = reports.data?.filter((r) => !r.published) ?? []
  const withAccount = drafts.filter((d) => d.studentHasAccount).length
  const withoutAccount = drafts.length - withAccount
  const downloadZip = () => {
    setZipping(true)
    downloadFile('/teacher/monthly-reports/pdf-zip', {
      params: { classId: effectiveClass, month: `${month}-01` },
      fallbackName: 'bao-cao-thang.zip',
    })
      .catch((e) => toast.error(e.message))
      .finally(() => setZipping(false))
  }

  return (
    <Card>
      <div className="flex flex-col gap-3 border-b border-line px-5 py-3.5 lg:flex-row lg:items-end lg:justify-between">
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:w-[32rem]">
          <Field label="Lớp">
            {(id) => (
              <Select id={id} value={effectiveClass ?? ''} onChange={(e) => setClassId(e.target.value)}>
                {classes.data?.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.className}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          <Field label="Tháng">
            {(id) => (
              <Input id={id} type="month" value={month} max={isoDate(new Date()).slice(0, 7)} onChange={(e) => setMonth(e.target.value)} />
            )}
          </Field>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button
            variant="secondary"
            size="sm"
            disabled={!effectiveClass || generate.isPending}
            onClick={() =>
              generate.mutate(
                { classId: Number(effectiveClass), month: `${month}-01` },
                { onSuccess: (list) => toast.success(`Đã tạo/cập nhật ${list.length} báo cáo nháp`), onError: fail },
              )
            }
          >
            <RefreshCw className="size-4" strokeWidth={1.5} /> Tạo / cập nhật báo cáo
          </Button>
          {(reports.data?.length ?? 0) > 0 && (
            <Button variant="secondary" size="sm" disabled={zipping} onClick={downloadZip}>
              <FileArchive className="size-4" strokeWidth={1.5} /> {zipping ? 'Đang nén…' : 'Tải PDF cả lớp (.zip)'}
            </Button>
          )}
          {drafts.length > 0 && (
            <Button variant="solid" size="sm" disabled={publish.isPending} onClick={() => setConfirmSend(true)}>
              <Send className="size-4" strokeWidth={1.5} /> Gửi {drafts.length} báo cáo
            </Button>
          )}
        </div>
      </div>
      <QueryState query={reports}>
        {(list) => (
          <DataTable
            rows={list}
            onRowClick={(r) => setOpen(r.id)}
            mobileTitle={(r) => r.studentName}
            empty={
              <EmptyState
                icon={FileBarChart}
                title="Chưa có báo cáo tháng này"
                description="Bấm “Tạo / cập nhật báo cáo” để hệ thống tổng hợp chuyên cần, điểm, bài kiểm tra và học phí."
              />
            }
            columns={[
              {
                key: 'student',
                header: 'Học viên',
                hideOnMobile: true,
                render: (r) => <span className="font-medium">{r.studentName}</span>,
              },
              { key: 'rate', header: 'Chuyên cần', render: (r) => (r.attendanceRate == null ? '—' : `${r.attendanceRate}%`) },
              { key: 'final', header: 'Điểm tổng', render: (r) => points(r.finalScore) },
              {
                key: 'comment',
                header: 'Nhận xét',
                render: (r) =>
                  r.teacherComment ? (
                    <span className="line-clamp-1">{r.teacherComment}</span>
                  ) : (
                    <span className="text-ink-muted">Chưa có</span>
                  ),
              },
              {
                key: 'status',
                header: 'Trạng thái',
                render: (r) => (
                  <span className="flex flex-wrap gap-1">
                    <Badge tone={r.published ? 'success' : 'neutral'}>{r.published ? 'Đã gửi' : 'Nháp'}</Badge>
                    {!r.studentHasAccount && <Badge>Không tài khoản · tải PDF gửi</Badge>}
                  </span>
                ),
              },
            ]}
          />
        )}
      </QueryState>
      {open && (
        <MonthlyReportModal
          key={open}
          reportId={open}
          ids={reports.data?.map((r) => r.id) ?? []}
          onNavigate={setOpen}
          onClose={() => setOpen(null)}
        />
      )}
      <ConfirmDialog
        open={confirmSend}
        onClose={() => setConfirmSend(false)}
        onConfirm={() =>
          publish.mutate(
            drafts.map((d) => d.id),
            {
              onSuccess: (r) => (toast.success(`Đã gửi ${r.published} báo cáo`), setConfirmSend(false)),
              onError: fail,
            },
          )
        }
        title={`Gửi ${drafts.length} báo cáo?`}
        description={
          <div className="flex flex-col gap-2">
            {withAccount > 0 && <p>{withAccount} học viên có tài khoản sẽ nhận thông báo và email.</p>}
            {withoutAccount > 0 && (
              <p>
                {withoutAccount} học viên không có tài khoản sẽ <strong>không</strong> nhận — tải PDF (hoặc PDF cả lớp) để gửi cho phụ
                huynh.
              </p>
            )}
          </div>
        }
        confirmLabel="Gửi báo cáo"
        tone="primary"
        pending={publish.isPending}
      />
    </Card>
  )
}

// ----- Excel templates (Module R) -----

function UploadModal({ template, sources, onClose }) {
  const upload = useUploadTemplate()
  const [name, setName] = useState(template?.name ?? '')
  const [source, setSource] = useState(template?.dataSource ?? sources[0]?.source)
  const [file, setFile] = useState(null)
  const submit = () => {
    const form = new FormData()
    if (file) form.append('file', file)
    form.append('dataSource', source)
    if (name) form.append('name', name)
    upload.mutate(
      { id: template?.id, form },
      {
        onSuccess: (t) => {
          toast[t.validationStatus === 'VALID' ? 'success' : 'warning'](
            t.validationStatus === 'VALID' ? 'Mẫu hợp lệ, có thể xuất báo cáo' : 'Đã lưu mẫu nhưng còn lỗi, xem chi tiết trong danh sách',
          )
          onClose()
        },
        onError: fail,
      },
    )
  }
  return (
    <Modal
      open
      onClose={onClose}
      size="md"
      title={template ? 'Cập nhật mẫu' : 'Tải mẫu Excel lên'}
      subtitle="Tệp .xlsx có các ô {{...}}; dòng chứa {{row.…}} được lặp cho mỗi học viên/phiếu."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={submit} disabled={upload.isPending || (!template && !file)}>
            <Upload className="size-4" strokeWidth={1.5} /> Lưu mẫu
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        <Field label="Tên mẫu">
          {(id) => (
            <Input id={id} value={name} maxLength={150} onChange={(e) => setName(e.target.value)} placeholder="VD: Sổ điểm danh tháng" />
          )}
        </Field>
        <Field label="Loại dữ liệu">
          {(id) => (
            <Select id={id} value={source} onChange={(e) => setSource(e.target.value)}>
              {sources.map((s) => (
                <option key={s.source} value={s.source}>
                  {s.label}
                </option>
              ))}
            </Select>
          )}
        </Field>
        <Field label={template ? 'Tệp mới (để trống nếu giữ tệp cũ)' : 'Tệp .xlsx'}>
          {(id) => (
            <input
              id={id}
              type="file"
              accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
              onChange={(e) => setFile(e.target.files?.[0] ?? null)}
              className="block w-full text-sm file:mr-3 file:min-h-10 file:rounded-md file:border-0 file:bg-primary-soft file:px-4 file:text-primary"
            />
          )}
        </Field>
      </div>
    </Modal>
  )
}

function ExportModal({ template, spec, onClose }) {
  const classes = useClasses()
  const tests = useTests()
  const exportReport = useExportReport()
  const preview = usePreviewReport()
  const today = isoDate(new Date())
  const [classId, setClassId] = useState('')
  const [testId, setTestId] = useState('')
  const [from, setFrom] = useState(`${today.slice(0, 7)}-01`)
  const [to, setTo] = useState(today)
  // Grade components of a GRADES report, in column order (empty = grade book order)
  const [componentIds, setComponentIds] = useState([])
  const grades = spec.source === 'GRADES'
  const effectiveClassId = classId || classes.data?.[0]?.id
  const params = () => ({
    id: template.id,
    classId: spec.needsClass ? Number(effectiveClassId) : null,
    testId: spec.needsTest ? Number(testId || tests.data?.[0]?.id) : null,
    from: spec.needsPeriod ? from : null,
    to: spec.needsPeriod ? to : null,
    componentIds: grades && componentIds.length ? componentIds : null,
  })
  // A preview belongs to the parameters it was made with: changing them hides it
  const change = (setter) => (e) => (setter(e.target.value), preview.reset())
  // Components belong to a class: switching class clears the chosen ones
  const changeClass = (e) => (setClassId(e.target.value), setComponentIds([]), preview.reset())
  const run = () =>
    exportReport.mutate(params(), {
      onSuccess: (e) => {
        if (e.status === 'SUCCEEDED') {
          downloadFile(`/teacher/report-exports/${e.id}/file`, { fallbackName: `${template.name}.xlsx` }).catch((err) =>
            toast.error(err.message),
          )
          onClose()
        } else toast.error(e.errorMessage ?? 'Xuất báo cáo không thành công')
      },
      onError: fail,
    })
  return (
    <Modal
      open
      onClose={onClose}
      size={preview.data ? 'xl' : grades ? 'md' : 'sm'}
      title={`Xuất: ${template.name}`}
      subtitle={spec.label}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="secondary" onClick={() => preview.mutate(params(), { onError: fail })} disabled={preview.isPending}>
            <Eye className="size-4" strokeWidth={1.5} /> {preview.isPending ? 'Đang tạo…' : 'Xem trước'}
          </Button>
          <Button variant="solid" onClick={run} disabled={exportReport.isPending}>
            <Download className="size-4" strokeWidth={1.5} /> Xuất Excel
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-3">
        {spec.needsClass && (
          <Field label="Lớp">
            {(id) => (
              <Select id={id} value={classId} onChange={changeClass}>
                {classes.data?.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.className}
                  </option>
                ))}
              </Select>
            )}
          </Field>
        )}
        {grades && effectiveClassId && (
          <GradeComponentPicker
            classId={Number(effectiveClassId)}
            value={componentIds}
            onChange={(ids) => (setComponentIds(ids), preview.reset())}
          />
        )}
        {spec.needsTest && (
          <Field label="Bài kiểm tra">
            {(id) => (
              <Select id={id} value={testId} onChange={change(setTestId)}>
                {tests.data?.map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.title}
                  </option>
                ))}
              </Select>
            )}
          </Field>
        )}
        {spec.needsPeriod && (
          <div className="grid grid-cols-2 gap-3">
            <Field label="Từ ngày">{(id) => <Input id={id} type="date" value={from} onChange={change(setFrom)} />}</Field>
            <Field label="Đến ngày">{(id) => <Input id={id} type="date" value={to} onChange={change(setTo)} />}</Field>
          </div>
        )}
        {preview.data && (
          <section className="mt-2 flex flex-col gap-2">
            <h3 className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">Xem trước (chưa lưu tệp)</h3>
            <SheetPreview sheets={preview.data} />
          </section>
        )}
      </div>
    </Modal>
  )
}

function GuideCard({ sources }) {
  const [source, setSource] = useState(sources[0]?.source)
  const spec = sources.find((s) => s.source === source)
  return (
    <Card>
      <CardHeader title="Cách tạo mẫu" subtitle="Ô dữ liệu viết dạng {{tên}}" />
      <CardBody className="flex flex-col gap-3 text-sm">
        <ol className="list-decimal space-y-1 pl-5 text-ink-muted">
          <li>Tải mẫu gợi ý bên dưới hoặc mở file Excel của bạn.</li>
          <li>
            Gõ <code className="rounded bg-app px-1">{'{{class.name}}'}</code> vào ô cần điền một giá trị.
          </li>
          <li>
            Một dòng chứa <code className="rounded bg-app px-1">{'{{row.student_name}}'}</code>… sẽ lặp cho từng học viên; công thức trong
            dòng được chép theo.
          </li>
          <li>Tải lên, hệ thống kiểm tra các ô không hợp lệ.</li>
        </ol>
        {source === 'GRADES' && (
          <p className="text-ink-muted">
            Đầu điểm thứ N là đầu điểm thứ N bạn chọn khi xuất (không chọn: theo thứ tự trong bảng điểm).{' '}
            <code className="rounded bg-app px-1">{'{{component_N.period}}'}</code> là kỳ của đầu điểm, vd. &quot;Tháng 09/2026&quot;.
          </p>
        )}
        <Select value={source} onChange={(e) => setSource(e.target.value)} aria-label="Loại dữ liệu">
          {sources.map((s) => (
            <option key={s.source} value={s.source}>
              {s.label}
            </option>
          ))}
        </Select>
        <Button
          variant="secondary"
          size="sm"
          onClick={() =>
            downloadFile(`/teacher/report-templates/samples/${source}`, { fallbackName: 'mau.xlsx' }).catch((e) => toast.error(e.message))
          }
        >
          <Download className="size-4" strokeWidth={1.5} /> Tải mẫu gợi ý
        </Button>
        {spec && (
          <div className="max-h-72 overflow-y-auto rounded-md border border-line">
            <table className="w-full text-xs">
              <tbody>
                {[...spec.singles, ...spec.rowFields]
                  .filter((f) => !/component_([4-9]|10)/.test(f.key))
                  .map((f) => (
                    <tr key={f.key} className="border-b border-line/70 last:border-0">
                      <td className="px-2 py-1.5 font-mono whitespace-nowrap text-primary">{`{{${f.key}}}`}</td>
                      <td className="px-2 py-1.5 text-ink-muted">{f.label}</td>
                    </tr>
                  ))}
                {source === 'GRADES' && (
                  <tr>
                    <td className="px-2 py-1.5 font-mono whitespace-nowrap text-primary">{'{{component_4…10.*}}'}</td>
                    <td className="px-2 py-1.5 text-ink-muted">Tương tự cho đầu điểm thứ 4 đến 10</td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        )}
      </CardBody>
    </Card>
  )
}

function ExcelTab() {
  const guide = useReportGuide()
  const templates = useReportTemplates()
  const exports = useReportExports()
  const remove = useDeleteTemplate()
  const [uploading, setUploading] = useState(null) // 'new' | template
  const [exporting, setExporting] = useState(null)
  const sources = guide.data?.sources ?? []
  const specOf = (t) => sources.find((s) => s.source === t.dataSource)
  return (
    <div className="grid grid-cols-1 gap-5 xl:grid-cols-[1fr_22rem]">
      <div className="flex flex-col gap-5">
        <Card>
          <CardHeader
            title="Mẫu báo cáo"
            subtitle={
              guide.data
                ? `Đã dùng ${guide.data.usedTemplates}${guide.data.maxTemplates != null ? `/${guide.data.maxTemplates}` : ''} mẫu`
                : undefined
            }
            actions={
              <Button variant="solid" size="sm" onClick={() => setUploading('new')}>
                <Upload className="size-4" strokeWidth={1.5} /> Tải mẫu lên
              </Button>
            }
          />
          <QueryState query={templates}>
            {(list) =>
              list.length === 0 ? (
                <EmptyState
                  icon={FileSpreadsheet}
                  title="Chưa có mẫu nào"
                  description="Tạo file Excel theo đúng mẫu nhà trường/trung tâm của bạn, hệ thống sẽ đổ dữ liệu vào."
                />
              ) : (
                <ul className="divide-y divide-line">
                  {list.map((t) => (
                    <li key={t.id} className="flex flex-col gap-2 px-5 py-3.5 sm:flex-row sm:items-start sm:justify-between">
                      <div className="min-w-0">
                        <p className="font-medium">{t.name}</p>
                        <p className="text-xs text-ink-muted">
                          {t.dataSourceLabel} · {t.fileName} · {fileSize(t.fileSize)} · {t.placeholderCount} ô dữ liệu
                        </p>
                        <div className="mt-1">
                          <StatusBadge status={TEMPLATE_VALIDATION[t.validationStatus]} />
                        </div>
                        {t.problems.length > 0 && (
                          <ul className="mt-2 list-disc space-y-0.5 pl-5 text-xs text-danger">
                            {t.problems.slice(0, 6).map((p, i) => (
                              <li key={i}>
                                {p.cell ? `${p.sheet}!${p.cell}: ` : ''}
                                {p.message}
                              </li>
                            ))}
                          </ul>
                        )}
                      </div>
                      <div className="flex shrink-0 flex-wrap gap-1">
                        <Button variant="solid" size="xs" disabled={t.validationStatus !== 'VALID'} onClick={() => setExporting(t)}>
                          <Download className="size-3.5" strokeWidth={1.5} /> Xuất
                        </Button>
                        <Button variant="ghost" size="xs" onClick={() => setUploading(t)}>
                          Sửa
                        </Button>
                        <Button
                          variant="ghost"
                          size="xs"
                          onClick={() =>
                            downloadFile(`/teacher/report-templates/${t.id}/file`, { fallbackName: t.fileName }).catch((e) =>
                              toast.error(e.message),
                            )
                          }
                        >
                          Tải mẫu
                        </Button>
                        <Button
                          variant="danger-ghost"
                          size="icon"
                          aria-label="Xoá mẫu"
                          onClick={() => window.confirm(`Xoá mẫu "${t.name}"?`) && remove.mutate(t.id)}
                        >
                          <Trash2 className="size-4" strokeWidth={1.5} />
                        </Button>
                      </div>
                    </li>
                  ))}
                </ul>
              )
            }
          </QueryState>
        </Card>
        <Card>
          <CardHeader title="Báo cáo đã xuất" subtitle="Tệp được giữ 24 giờ" />
          <QueryState query={exports}>
            {(list) => (
              <DataTable
                rows={list}
                mobileTitle={(e) => e.templateName}
                empty={<EmptyState title="Chưa xuất báo cáo nào" />}
                columns={[
                  { key: 'name', header: 'Mẫu', hideOnMobile: true, render: (e) => <span className="font-medium">{e.templateName}</span> },
                  { key: 'at', header: 'Lúc', render: (e) => dateTime(e.requestedAt) },
                  { key: 'status', header: 'Trạng thái', render: (e) => <StatusBadge status={EXPORT_STATUS[e.status]} /> },
                  {
                    key: 'file',
                    header: '',
                    className: 'text-right',
                    render: (e) =>
                      e.downloadable ? (
                        <Button
                          variant="ghost"
                          size="xs"
                          onClick={() => downloadFile(`/teacher/report-exports/${e.id}/file`).catch((err) => toast.error(err.message))}
                        >
                          <Download className="size-3.5" strokeWidth={1.5} /> Tải
                        </Button>
                      ) : (
                        <span className="text-xs text-ink-muted">{e.errorMessage ?? 'Hết hạn'}</span>
                      ),
                  },
                ]}
              />
            )}
          </QueryState>
        </Card>
      </div>
      {sources.length > 0 && <GuideCard sources={sources} />}
      {uploading && <UploadModal template={uploading === 'new' ? null : uploading} sources={sources} onClose={() => setUploading(null)} />}
      {exporting && specOf(exporting) && <ExportModal template={exporting} spec={specOf(exporting)} onClose={() => setExporting(null)} />}
    </div>
  )
}

export default function ReportsPage() {
  const [params, setParams] = useSearchParams()
  const tab = params.get('tab') ?? 'monthly'
  return (
    <>
      <PageHeader
        icon={FileBarChart}
        eyebrow="Báo cáo & đánh giá"
        title="Báo cáo & mẫu Excel của tôi"
        description="Báo cáo tháng gửi học viên/phụ huynh, và xuất Excel theo đúng mẫu bạn tự thiết kế."
      />
      <Tabs tabs={TABS} value={tab} onChange={(v) => setParams(v === 'monthly' ? {} : { tab: v })} className="mb-5" />
      <Reveal variant="app">{tab === 'monthly' ? <MonthlyTab /> : <ExcelTab />}</Reveal>
    </>
  )
}
