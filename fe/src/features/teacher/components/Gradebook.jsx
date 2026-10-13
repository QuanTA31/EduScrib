import { useEffect, useMemo, useRef, useState } from 'react'
import { useBlocker } from 'react-router'
import { useForm, useWatch } from 'react-hook-form'
import { toast } from 'sonner'
import {
  BookmarkPlus,
  CalendarCheck,
  Copy,
  Eye,
  EyeOff,
  FileSpreadsheet,
  LayoutTemplate,
  MessageSquareText,
  Pencil,
  Plus,
  Save,
  Trash2,
} from 'lucide-react'
import { Card, CardHeader } from '../../../components/ui/Card.jsx'
import Button from '../../../components/ui/Button.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import Modal from '../../../components/ui/Modal.jsx'
import { Checkbox, Field, Input, Select, Textarea } from '../../../components/ui/Field.jsx'
import CopyFromClassModal from './CopyFromClassModal.jsx'
import { ApplyGradeTemplateModal, SaveGradeTemplateModal } from './GradeTemplateModals.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import {
  useAddGradeItem,
  useCopyGradeStructure,
  useCreateComponent,
  useDeleteComponent,
  useDeleteGradeItem,
  useGradebook,
  usePublishComponent,
  usePublishFinal,
  useSaveScores,
  useUpdateComponent,
} from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { score } from '../../../lib/format.js'
import { downloadFile } from '../../../lib/download.js'
import { GRADE_PERIOD_TYPES } from '../../../lib/labels.js'

/** Edits the teacher's remark on one score (kept in the unsaved draft until "Lưu điểm"). */
function NoteModal({ cell, onSave, onClose }) {
  const [text, setText] = useState(cell.note ?? '')
  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title="Nhận xét cho điểm"
      subtitle={`${cell.studentName} · ${cell.itemName}. Học viên thấy nhận xét khi đầu điểm được công bố.`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={() => (onSave(text.trim()), onClose())}>
            Xong
          </Button>
        </>
      }
    >
      <Field label="Nhận xét" hint={`${text.length}/500 ký tự`}>
        {(id) => (
          <Textarea
            id={id}
            rows={3}
            maxLength={500}
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="VD: Trình bày tốt, cần cẩn thận phần tính toán."
          />
        )}
      </Field>
    </Modal>
  )
}

const pad2 = (n) => String(n).padStart(2, '0')

/** Period fields of the form → { periodStart, periodEnd } sent to the API (BE normalizes to the whole period). */
function periodBody(v) {
  const year = Number(v.periodYear)
  switch (v.periodType) {
    case 'DAY':
    case 'WEEK':
      return { periodStart: v.periodDate || null, periodEnd: null }
    case 'MONTH':
      return { periodStart: year ? `${year}-${pad2(v.periodMonth)}-01` : null, periodEnd: null }
    case 'QUARTER':
      return { periodStart: year ? `${year}-${pad2((Number(v.periodQuarter) - 1) * 3 + 1)}-01` : null, periodEnd: null }
    case 'YEAR':
      return { periodStart: year ? `${year}-01-01` : null, periodEnd: null }
    case 'COURSE':
      return { periodStart: v.periodDate || null, periodEnd: v.periodEnd || null }
    default:
      return { periodStart: null, periodEnd: null }
  }
}

/** Inputs for the chosen grading period type: a day, month + year, quarter + year, year, or a from–to range. */
function PeriodInputs({ type, register }) {
  const yearInput = (id) => <Input id={id} type="number" min="2000" max="2100" inputMode="numeric" {...register('periodYear')} />
  if (type === 'DAY' || type === 'WEEK') {
    return (
      <Field label={type === 'DAY' ? 'Ngày' : 'Một ngày trong tuần'} hint={type === 'WEEK' ? 'Tính từ Thứ 2 đến Chủ nhật' : undefined}>
        {(id) => <Input id={id} type="date" {...register('periodDate')} />}
      </Field>
    )
  }
  if (type === 'MONTH' || type === 'QUARTER') {
    return (
      <div className="grid grid-cols-2 gap-3">
        <Field label={type === 'MONTH' ? 'Tháng' : 'Quý'}>
          {(id) =>
            type === 'MONTH' ? (
              <Select id={id} {...register('periodMonth')}>
                {Array.from({ length: 12 }, (_, i) => (
                  <option key={i} value={i + 1}>
                    Tháng {i + 1}
                  </option>
                ))}
              </Select>
            ) : (
              <Select id={id} {...register('periodQuarter')}>
                {[1, 2, 3, 4].map((q) => (
                  <option key={q} value={q}>
                    Quý {q}
                  </option>
                ))}
              </Select>
            )
          }
        </Field>
        <Field label="Năm">{yearInput}</Field>
      </div>
    )
  }
  if (type === 'YEAR') return <Field label="Năm">{yearInput}</Field>
  if (type === 'COURSE') {
    return (
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Từ ngày">{(id) => <Input id={id} type="date" {...register('periodDate')} />}</Field>
        <Field label="Đến ngày">{(id) => <Input id={id} type="date" {...register('periodEnd')} />}</Field>
      </div>
    )
  }
  return null
}

function ComponentModal({ open, onClose, classId, component }) {
  const create = useCreateComponent(classId)
  const update = useUpdateComponent()
  const [today] = useState(() => new Date())
  const values = useMemo(() => {
    const start = component?.periodStart ?? ''
    const month = start ? Number(start.slice(5, 7)) : today.getMonth() + 1
    return {
      componentName: component?.componentName ?? '',
      weightPercent: component?.weightPercent ?? '',
      description: component?.description ?? '',
      sourceType: component?.sourceType ?? 'MANUAL',
      dropLowest: component?.dropLowest ?? false,
      periodType: component?.periodType ?? 'NONE',
      periodDate: start,
      periodEnd: component?.periodEnd ?? '',
      periodMonth: month,
      periodQuarter: Math.floor((month - 1) / 3) + 1,
      periodYear: start ? Number(start.slice(0, 4)) : today.getFullYear(),
    }
  }, [component, today])
  const { register, control, handleSubmit, formState } = useForm({ values })
  const attendance = useWatch({ control, name: 'sourceType' }) === 'ATTENDANCE'
  const periodType = useWatch({ control, name: 'periodType' })
  const onSubmit = (v) => {
    const body = {
      componentName: v.componentName,
      weightPercent: Number(v.weightPercent),
      description: v.description || null,
      sourceType: v.sourceType,
      dropLowest: v.sourceType === 'ATTENDANCE' ? false : v.dropLowest,
      periodType: v.periodType,
      ...periodBody(v),
    }
    const promise = component
      ? update.mutateAsync({ id: component.id, ...body, displayOrder: component.displayOrder })
      : create.mutateAsync(body)
    promise.then(() => (toast.success('Đã lưu đầu điểm'), onClose())).catch((e) => toast.error(errorMessage(e)))
  }
  return (
    <Modal
      open={open}
      onClose={onClose}
      size="sm"
      title={component ? 'Sửa đầu điểm' : 'Thêm đầu điểm'}
      subtitle="Thang điểm 10. Mỗi đầu điểm có thể gồm nhiều cột điểm nhỏ, lấy trung bình."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)}>
            Lưu
          </Button>
        </>
      }
    >
      <form className="grid gap-4" onSubmit={handleSubmit(onSubmit)} noValidate>
        <Field label="Tên đầu điểm" required error={formState.errors.componentName && 'Nhập tên đầu điểm'}>
          {(id) => <Input id={id} placeholder="VD: 15 phút" {...register('componentName', { required: true })} />}
        </Field>
        <Field label="Trọng số (%)" required hint="Tổng các đầu điểm phải bằng 100% để tính điểm tổng">
          {(id) => <Input id={id} type="number" min="0.01" max="100" step="0.01" {...register('weightPercent', { required: true })} />}
        </Field>
        <Field label="Mô tả">{(id) => <Input id={id} {...register('description')} />}</Field>
        <Field
          label="Cách lấy điểm"
          hint={
            component
              ? 'Không đổi được sau khi tạo.'
              : 'Chuyên cần: điểm = 10 × (có mặt + đi muộn) / số buổi đã điểm danh, không tính buổi vắng có phép. Tối đa 1 đầu điểm chuyên cần mỗi lớp.'
          }
        >
          {(id) => (
            <Select id={id} disabled={!!component} {...register('sourceType')}>
              <option value="MANUAL">Giáo viên nhập điểm</option>
              <option value="ATTENDANCE">Tự tính từ điểm danh (chuyên cần)</option>
            </Select>
          )}
        </Field>
        {!attendance && (
          <Checkbox
            label="Bỏ 1 điểm thấp nhất"
            description="Khi học viên có từ 2 điểm trở lên trong đầu điểm này."
            {...register('dropLowest')}
          />
        )}
        <Field
          label="Kỳ chấm điểm"
          hint={
            attendance
              ? 'Chỉ là nhãn để chọn khi xuất báo cáo — điểm chuyên cần vẫn tính trên mọi buổi đã điểm danh.'
              : 'Dùng để chọn đúng đầu điểm khi xuất báo cáo (vd. so sánh tháng 9 và tháng 10). Điểm vẫn tính từ các cột điểm của đầu điểm.'
          }
        >
          {(id) => (
            <Select id={id} {...register('periodType')}>
              {Object.entries(GRADE_PERIOD_TYPES).map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </Select>
          )}
        </Field>
        <PeriodInputs type={periodType} register={register} />
      </form>
    </Modal>
  )
}

/** Ids of score columns where at least one student already has a score (an empty cell there means a missing score). */
function filledColumnIds(rows) {
  const ids = new Set()
  rows.forEach((row) => Object.entries(row.scores).forEach(([itemId, value]) => value != null && ids.add(Number(itemId))))
  return ids
}

/** Why a student's final score is empty: weight not 100%, or the list of components that lack scores. */
function missingReason(book, row, weightOk) {
  if (!weightOk) return 'Tổng trọng số chưa đủ 100%'
  const names = book.components
    .filter((c) => (c.sourceType === 'ATTENDANCE' ? row.componentAverages[c.id] == null : c.items.some((i) => row.scores[i.id] == null)))
    .map((c) => c.componentName)
  return names.length ? `Thiếu: ${names.join(', ')}` : 'Chưa đủ điểm để tính điểm tổng'
}

export default function Gradebook({ classId, onDirtyChange }) {
  const query = useGradebook(classId)
  const saveScores = useSaveScores(classId)
  const publish = usePublishComponent()
  const publishFinal = usePublishFinal(classId)
  const addItem = useAddGradeItem()
  const deleteItem = useDeleteGradeItem()
  const deleteComponent = useDeleteComponent()
  const copyStructure = useCopyGradeStructure(classId)
  const [draft, setDraft] = useState({})
  // Unsaved remarks: "enrollmentId:itemId" -> note ("" clears)
  const [noteDraft, setNoteDraft] = useState({})
  const [modal, setModal] = useState(null)

  const key = (enrollmentId, itemId) => `${enrollmentId}:${itemId}`
  const dirty = new Set([...Object.keys(draft), ...Object.keys(noteDraft)]).size
  const tableRef = useRef(null)

  // Report unsaved scores to the page (tab switches) and clear on unmount
  useEffect(() => {
    onDirtyChange?.(dirty)
  }, [dirty, onDirtyChange])
  useEffect(() => () => onDirtyChange?.(0), [onDirtyChange])

  // Warn before closing / reloading the browser tab while scores are unsaved
  useEffect(() => {
    if (!dirty) return undefined
    const handler = (e) => {
      e.preventDefault()
      e.returnValue = ''
    }
    window.addEventListener('beforeunload', handler)
    return () => window.removeEventListener('beforeunload', handler)
  }, [dirty])

  // Warn before in-app navigation (sidebar, links, back button) while scores are unsaved
  const blocker = useBlocker(dirty > 0)
  useEffect(() => {
    if (blocker.state !== 'blocked') return
    if (window.confirm(`Còn ${dirty} điểm chưa lưu. Rời khỏi bảng điểm?`)) blocker.proceed()
    else blocker.reset()
  }, [blocker, dirty])

  /** Focuses the score input at row r / column c of the grid (no-op outside the grid). */
  const focusCell = (r, c) => {
    const input = tableRef.current?.querySelector(`input[data-cell="${r}:${c}"]`)
    if (input) {
      input.focus()
      input.select()
    }
  }

  /** Spreadsheet-like moves: Enter / ↓ next student, ↑ previous, ← → at the edge of the text change column. */
  const onCellKeyDown = (e, r, c) => {
    const { selectionStart, selectionEnd, value } = e.currentTarget
    if (e.key === 'Enter' || e.key === 'ArrowDown') focusCell(r + (e.shiftKey && e.key === 'Enter' ? -1 : 1), c)
    else if (e.key === 'ArrowUp') focusCell(r - 1, c)
    else if (e.key === 'ArrowRight' && selectionStart === value.length && selectionEnd === value.length) focusCell(r, c + 1)
    else if (e.key === 'ArrowLeft' && selectionStart === 0 && selectionEnd === 0) focusCell(r, c - 1)
    else return
    e.preventDefault()
  }

  /**
   * Pasting a block copied from Excel / Google Sheets (tab-separated columns, one line per student) fills the grid
   * from the focused cell; cells outside the grid are ignored. A single value pastes normally.
   */
  const onCellPaste = (e, r, c, rows, columns) => {
    const text = e.clipboardData.getData('text/plain')
    if (!/[\t\n]/.test(text.trim())) return
    e.preventDefault()
    const lines = text.replace(/\r/g, '').replace(/\n+$/, '').split('\n')
    const updates = {}
    lines.forEach((line, i) =>
      line.split('\t').forEach((cell, j) => {
        const row = rows[r + i]
        const column = columns[c + j]
        if (row && column) updates[key(row.enrollmentId, column.id)] = cell.trim()
      }),
    )
    const count = Object.keys(updates).length
    if (!count) return
    setDraft((prev) => ({ ...prev, ...updates }))
    toast.success(`Đã dán ${count} ô điểm — kiểm tra rồi bấm "Lưu điểm"`)
  }

  const save = () => {
    const rows = Object.fromEntries((query.data?.rows ?? []).map((r) => [r.enrollmentId, r]))
    const scores = [...new Set([...Object.keys(draft), ...Object.keys(noteDraft)])].map((k) => {
      const [enrollmentId, gradeItemId] = k.split(':').map(Number)
      // A note-only change re-sends the saved score (an empty score would delete it)
      const value = k in draft ? draft[k] : (rows[enrollmentId]?.scores[gradeItemId] ?? '')
      return {
        enrollmentId,
        gradeItemId,
        score: value === '' ? null : Number(String(value).replace(',', '.')),
        note: k in noteDraft ? noteDraft[k] : null,
      }
    })
    if (scores.some((s) => s.score != null && (Number.isNaN(s.score) || s.score < 0 || s.score > 10))) {
      toast.error('Điểm phải từ 0 đến 10')
      return
    }
    saveScores.mutate(scores, {
      onSuccess: () => {
        setDraft({})
        setNoteDraft({})
        toast.success('Đã lưu điểm')
      },
      onError: (e) => toast.error(errorMessage(e)),
    })
  }

  return (
    <QueryState query={query}>
      {(book) => {
        const weightOk = Number(book.totalWeightPercent) === 100
        // Every score column in display order, and the first column index of each component
        const columns = book.components.flatMap((c) => c.items)
        const filledColumns = filledColumnIds(book.rows)
        const hiddenNames = book.components.filter((c) => !c.published).map((c) => c.componentName)
        const finalBlocked = !book.finalGradePublished && hiddenNames.length > 0
        const finalHint = `Công bố các đầu điểm trước: ${hiddenNames.join(', ')}`
        const missingStudents = weightOk ? book.rows.filter((r) => r.finalScore == null).length : 0
        const accountCount = book.rows.filter((r) => r.hasAccount).length
        /** Checks unsaved scores and asks for confirmation before publishing a component or the final grade. */
        const confirmPublish = (label) => {
          if (dirty) {
            toast.error('Lưu điểm trước khi công bố')
            return false
          }
          return window.confirm(
            `Công bố "${label}" cho ${book.rows.length} học viên? ${accountCount} học viên có tài khoản sẽ nhận thông báo trong app.`,
          )
        }
        const columnOffset = {}
        book.components.reduce((offset, c) => ((columnOffset[c.id] = offset), offset + c.items.length), 0)
        return (
          <Card>
            <CardHeader
              title="Bảng điểm"
              subtitle={`Tổng trọng số: ${score(book.totalWeightPercent)}%${weightOk ? '' : ' — cần đủ 100% để tính điểm tổng'}${
                missingStudents ? ` · ${missingStudents} học viên còn thiếu điểm` : ''
              }`}
              actions={
                <>
                  <Button variant="secondary" size="sm" onClick={() => setModal({ type: 'component' })}>
                    <Plus className="size-4" strokeWidth={1.5} /> Đầu điểm
                  </Button>
                  {book.components.length > 0 && (
                    <Button variant="secondary" size="sm" onClick={() => setModal({ type: 'save-template' })}>
                      <BookmarkPlus className="size-4" strokeWidth={1.5} /> Lưu thành mẫu
                    </Button>
                  )}
                  {book.components.length > 0 && (
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={() =>
                        downloadFile(`/teacher/classes/${classId}/gradebook/export`, { fallbackName: 'bang-diem.xlsx' }).catch((e) =>
                          toast.error(e.message),
                        )
                      }
                    >
                      <FileSpreadsheet className="size-4" strokeWidth={1.5} /> Xuất Excel
                    </Button>
                  )}
                  <Button
                    variant={book.finalGradePublished ? 'secondary' : 'ghost'}
                    size="sm"
                    disabled={finalBlocked}
                    title={finalBlocked ? finalHint : undefined}
                    onClick={() => {
                      if (!book.finalGradePublished && !confirmPublish('điểm tổng')) return
                      publishFinal.mutate(!book.finalGradePublished, {
                        onSuccess: () => toast.success(book.finalGradePublished ? 'Đã ẩn điểm tổng' : 'Đã công bố điểm tổng'),
                        onError: (e) => toast.error(errorMessage(e)),
                      })
                    }}
                  >
                    {book.finalGradePublished ? (
                      <EyeOff className="size-4" strokeWidth={1.5} />
                    ) : (
                      <Eye className="size-4" strokeWidth={1.5} />
                    )}
                    {book.finalGradePublished ? 'Ẩn điểm tổng' : 'Công bố điểm tổng'}
                  </Button>
                  <Button variant="solid" size="sm" onClick={save} disabled={!dirty || saveScores.isPending}>
                    <Save className="size-4" strokeWidth={1.5} /> Lưu điểm{dirty ? ` (${dirty})` : ''}
                  </Button>
                </>
              }
            />
            {finalBlocked && <p className="px-4 pb-2 text-xs text-ink-muted">{finalHint}</p>}
            {book.components.length === 0 ? (
              <EmptyState
                title="Chưa có đầu điểm"
                description="Tạo các đầu điểm (VD: Miệng 10%, 15 phút 20%, Giữa kỳ 30%, Cuối kỳ 40%). Học viên chỉ thấy điểm của đầu điểm đã công bố."
                action={
                  <div className="flex flex-wrap justify-center gap-2">
                    <Button variant="secondary" size="sm" onClick={() => setModal({ type: 'copy' })}>
                      <Copy className="size-4" strokeWidth={1.5} /> Sao chép từ lớp khác
                    </Button>
                    <Button variant="secondary" size="sm" onClick={() => setModal({ type: 'apply-template' })}>
                      <LayoutTemplate className="size-4" strokeWidth={1.5} /> Dùng mẫu của tôi
                    </Button>
                    <Button variant="solid" size="sm" onClick={() => setModal({ type: 'component' })}>
                      Thêm đầu điểm
                    </Button>
                  </div>
                }
              />
            ) : book.rows.length === 0 ? (
              <EmptyState title="Lớp chưa có học viên" />
            ) : (
              <div className="overflow-x-auto" ref={tableRef}>
                <table className="w-full min-w-max border-collapse text-sm">
                  <thead>
                    <tr className="border-b border-line">
                      <th
                        rowSpan={2}
                        scope="col"
                        className="sticky left-0 z-10 bg-paper px-4 py-2 text-left text-xs font-semibold uppercase tracking-wide text-ink-muted"
                      >
                        Học viên
                      </th>
                      {book.components.map((c) => (
                        <th key={c.id} colSpan={c.items.length + 1} scope="colgroup" className="border-l border-line px-3 py-2 text-left">
                          <div className="flex items-center justify-between gap-2">
                            <div>
                              <p className="text-xs font-semibold uppercase tracking-wide text-ink">
                                {c.componentName} <span className="font-normal text-ink-muted">· {score(c.weightPercent)}%</span>
                              </p>
                              <span className="mt-0.5 flex flex-wrap gap-1">
                                {c.periodLabel && <Badge tone="info">{c.periodLabel}</Badge>}
                                <Badge tone={c.published ? 'success' : 'neutral'}>{c.published ? 'Đã công bố' : 'Chưa công bố'}</Badge>
                                {c.sourceType === 'ATTENDANCE' && (
                                  <Badge tone="info">
                                    <CalendarCheck className="size-3" strokeWidth={2} /> Tự tính chuyên cần
                                  </Badge>
                                )}
                                {c.dropLowest && <Badge tone="primary">Bỏ điểm thấp nhất</Badge>}
                              </span>
                            </div>
                            <div className="flex">
                              <Button
                                variant="ghost"
                                size="icon"
                                aria-label={c.published ? `Ẩn ${c.componentName}` : `Công bố ${c.componentName}`}
                                onClick={() => {
                                  if (!c.published && !confirmPublish(c.componentName)) return
                                  publish.mutate(
                                    { id: c.id, published: !c.published },
                                    {
                                      onSuccess: () =>
                                        toast.success(
                                          c.published
                                            ? book.finalGradePublished
                                              ? 'Đã ẩn đầu điểm — điểm tổng cũng đã được ẩn'
                                              : 'Đã ẩn đầu điểm'
                                            : 'Đã công bố cho cả lớp (thông báo trong app)',
                                        ),
                                      onError: (e) => toast.error(errorMessage(e)),
                                    },
                                  )
                                }}
                              >
                                {c.published ? (
                                  <EyeOff className="size-4" strokeWidth={1.5} />
                                ) : (
                                  <Eye className="size-4" strokeWidth={1.5} />
                                )}
                              </Button>
                              {c.sourceType !== 'ATTENDANCE' && (
                                <Button
                                  variant="ghost"
                                  size="icon"
                                  aria-label={`Thêm cột điểm vào ${c.componentName}`}
                                  onClick={() =>
                                    addItem.mutate({ componentId: c.id, itemName: `${c.componentName} ${c.items.length + 1}` })
                                  }
                                >
                                  <Plus className="size-4" strokeWidth={1.5} />
                                </Button>
                              )}
                              <Button
                                variant="ghost"
                                size="icon"
                                aria-label={`Sửa ${c.componentName}`}
                                onClick={() => setModal({ type: 'component', component: c })}
                              >
                                <Pencil className="size-4" strokeWidth={1.5} />
                              </Button>
                              <Button
                                variant="danger-ghost"
                                size="icon"
                                aria-label={`Xoá ${c.componentName}`}
                                onClick={() =>
                                  window.confirm(`Xoá đầu điểm "${c.componentName}" và toàn bộ điểm?`) && deleteComponent.mutate(c.id)
                                }
                              >
                                <Trash2 className="size-4" strokeWidth={1.5} />
                              </Button>
                            </div>
                          </div>
                        </th>
                      ))}
                      <th
                        rowSpan={2}
                        scope="col"
                        className="sticky right-0 z-10 border-l border-line bg-paper px-4 py-2 text-right text-xs font-semibold uppercase tracking-wide text-ink"
                      >
                        Điểm tổng
                      </th>
                    </tr>
                    <tr className="border-b border-line bg-app/50">
                      {book.components.map((c) => (
                        <FragmentHeader key={c.id} component={c} onDeleteItem={(id) => deleteItem.mutate(id)} />
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {book.rows.map((row, rowIndex) => (
                      <tr key={row.enrollmentId} className="border-b border-line/70 hover:bg-app/40">
                        <th scope="row" className="sticky left-0 z-10 bg-paper px-4 py-2 text-left font-medium whitespace-nowrap">
                          {row.displayName}
                        </th>
                        {book.components.map((c) => (
                          <ScoreCells
                            key={c.id}
                            component={c}
                            row={row}
                            draft={draft}
                            onChange={(itemId, value) => setDraft((prev) => ({ ...prev, [key(row.enrollmentId, itemId)]: value }))}
                            cellKey={key}
                            rowIndex={rowIndex}
                            columnOffset={columnOffset[c.id]}
                            onKeyDown={onCellKeyDown}
                            onPaste={(e, r, col) => onCellPaste(e, r, col, book.rows, columns)}
                            noteDraft={noteDraft}
                            filledColumns={filledColumns}
                            onEditNote={(item, note) =>
                              setModal({
                                type: 'note',
                                cell: { key: key(row.enrollmentId, item.id), note, itemName: item.itemName, studentName: row.displayName },
                              })
                            }
                          />
                        ))}
                        <td className="sticky right-0 z-10 border-l border-line bg-paper px-4 py-2 text-right text-base font-semibold text-primary">
                          {row.finalScore == null ? (
                            <span title={missingReason(book, row, weightOk)} aria-label={missingReason(book, row, weightOk)}>
                              —
                            </span>
                          ) : (
                            score(row.finalScore)
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                <p className="border-t border-line px-4 py-2.5 text-xs text-ink-muted">
                  Mẹo: Enter hoặc ↑ ↓ để chuyển học viên, ← → ở đầu/cuối ô để chuyển cột. Sao chép một vùng điểm trong Excel rồi dán
                  (Ctrl+V) vào ô bắt đầu để điền nhiều ô cùng lúc. Biểu tượng bóng thoại cạnh mỗi ô để ghi nhận xét cho điểm đó.
                </p>
              </div>
            )}
            <ComponentModal
              open={modal?.type === 'component'}
              onClose={() => setModal(null)}
              classId={classId}
              component={modal?.component}
            />
            {modal?.type === 'note' && (
              <NoteModal
                cell={modal.cell}
                onSave={(note) => setNoteDraft((prev) => ({ ...prev, [modal.cell.key]: note }))}
                onClose={() => setModal(null)}
              />
            )}
            {modal?.type === 'save-template' && (
              <SaveGradeTemplateModal classId={classId} defaultName={book.className} onClose={() => setModal(null)} />
            )}
            {modal?.type === 'apply-template' && <ApplyGradeTemplateModal classId={classId} onClose={() => setModal(null)} />}
            {modal?.type === 'copy' && (
              <CopyFromClassModal
                classId={classId}
                title="Sao chép đầu điểm từ lớp khác"
                subtitle="Chỉ chép tên đầu điểm, trọng số và cách tính; không chép điểm."
                label="Lấy đầu điểm của lớp"
                successMessage="Đã sao chép đầu điểm"
                mutation={copyStructure}
                onClose={() => setModal(null)}
              />
            )}
          </Card>
        )
      }}
    </QueryState>
  )
}

function FragmentHeader({ component, onDeleteItem }) {
  return (
    <>
      {component.items.map((item, index) => (
        <th
          key={item.id}
          scope="col"
          className={`px-2 py-1.5 text-center text-xs font-normal text-ink-muted ${index === 0 ? 'border-l border-line' : ''}`}
        >
          <span className="inline-flex items-center gap-1">
            {item.itemName}
            {component.items.length > 1 && (
              <button
                type="button"
                onClick={() => window.confirm(`Xoá cột "${item.itemName}"?`) && onDeleteItem(item.id)}
                className="inline-flex size-11 items-center justify-center rounded text-ink-muted hover:text-danger md:size-6"
                aria-label={`Xoá cột ${item.itemName}`}
              >
                <Trash2 className="size-3" strokeWidth={1.5} />
              </button>
            )}
          </span>
        </th>
      ))}
      <th scope="col" className="px-2 py-1.5 text-center text-xs font-semibold text-ink">
        TB
      </th>
    </>
  )
}

function ScoreCells({ component, row, draft, onChange, cellKey, rowIndex, columnOffset, onKeyDown, onPaste, noteDraft, filledColumns, onEditNote }) {
  return (
    <>
      {component.items.map((item, index) => {
        const k = cellKey(row.enrollmentId, item.id)
        // Saved scores shown with a decimal comma (vi-VN); save() accepts both "," and "."
        const value = k in draft ? draft[k] : row.scores[item.id] == null ? '' : String(row.scores[item.id]).replace('.', ',')
        const note = k in noteDraft ? noteDraft[k] : (row.notes?.[item.id] ?? '')
        // Empty cell in a column where classmates already have scores = missing score
        const missing = value === '' && component.sourceType !== 'ATTENDANCE' && filledColumns.has(item.id) && !(k in draft)
        return (
          <td key={item.id} className={`px-1.5 py-1.5 ${index === 0 ? 'border-l border-line' : ''}`}>
            <span className="inline-flex items-center gap-0.5">
              <input
                value={value}
                data-cell={`${rowIndex}:${columnOffset + index}`}
                onChange={(e) => onChange(item.id, e.target.value)}
                onKeyDown={(e) => onKeyDown(e, rowIndex, columnOffset + index)}
                onPaste={(e) => onPaste(e, rowIndex, columnOffset + index)}
                inputMode="decimal"
                aria-label={`${row.displayName} – ${item.itemName}${missing ? ' (thiếu điểm)' : ''}`}
                className={`h-10 w-16 rounded-md border text-center text-base md:h-8 md:text-sm ${
                  k in draft ? 'border-primary bg-primary-soft' : missing ? 'border-transparent bg-warning/10' : 'border-transparent bg-app/60'
                } focus:border-primary focus:outline-none`}
              />
              <button
                type="button"
                onClick={() => onEditNote(item, note)}
                disabled={value === ''}
                title={note || (value === '' ? 'Nhập điểm trước khi nhận xét' : 'Thêm nhận xét')}
                aria-label={note ? `Sửa nhận xét: ${note}` : `Thêm nhận xét cho ${row.displayName} – ${item.itemName}`}
                className={`inline-flex size-11 items-center justify-center rounded-md transition-colors disabled:opacity-30 md:size-7 ${
                  note ? 'text-primary' : k in noteDraft ? 'text-primary' : 'text-ink-muted/50 hover:text-primary'
                } ${k in noteDraft ? 'bg-primary-soft' : ''}`}
              >
                <MessageSquareText className="size-3.5" strokeWidth={note ? 2.25 : 1.5} />
              </button>
            </span>
          </td>
        )
      })}
      <td className="px-2 py-1.5 text-center font-medium text-ink">{score(row.componentAverages[component.id])}</td>
    </>
  )
}
