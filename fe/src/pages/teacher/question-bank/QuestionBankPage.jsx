import { useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { toast } from 'sonner'
import {
  CheckCircle2,
  ClipboardPaste,
  Copy,
  FilePlus2,
  FolderInput,
  FolderPlus,
  FolderTree,
  KeyRound,
  Library,
  ListChecks,
  Pencil,
  Plus,
  ScanText,
  Search,
  Trash2,
  TriangleAlert,
  X,
} from 'lucide-react'
import PageHeader from '../../../components/ui/PageHeader.jsx'
import StatCard from '../../../components/ui/StatCard.jsx'
import Button from '../../../components/ui/Button.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import Segmented from '../../../components/ui/Segmented.jsx'
import Modal from '../../../components/ui/Modal.jsx'
import { Card, CardHeader } from '../../../components/ui/Card.jsx'
import { Checkbox, Field, Input, Select } from '../../../components/ui/Field.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import QuestionFormModal from '../../../features/teacher/components/tests/QuestionFormModal.jsx'
import PartitionTree, { PartitionOptions } from '../../../features/teacher/components/question-bank/PartitionTree.jsx'
import { ALL, UNASSIGNED, selectionParams } from '../../../features/teacher/components/question-bank/partitionSelection.js'
import { DeletePartitionModal, PartitionModal } from '../../../features/teacher/components/question-bank/PartitionModals.jsx'
import PasteImportModal from '../../../features/teacher/components/question-bank/PasteImportModal.jsx'
import { offerRegrade } from '../../../features/teacher/components/question-bank/offerRegrade.js'
import {
  useBulkMoveQuestions,
  useDeleteQuestion,
  useDuplicateQuestion,
  usePartitions,
  useQuestions,
  useRegradeQuestion,
  useSetAnswer,
} from '../../../features/teacher/api.js'
import { errorMessage } from '../../../lib/api.js'
import { DIFFICULTY } from '../../../lib/labels.js'
import { choiceLetter, compactParams } from '../../../lib/format.js'

const fail = (e) => toast.error(errorMessage(e))

function UsageBadge({ usage }) {
  if (!usage?.testCount) return null
  const tone = usage.correctPercent == null ? 'neutral' : usage.correctPercent < 50 ? 'danger' : usage.correctPercent < 80 ? 'warning' : 'success'
  return (
    <Badge tone={tone}>
      {usage.testCount} bài thi{usage.correctPercent != null ? ` · ${usage.correctPercent}% đúng / ${usage.answeredCount} lượt` : ''}
    </Badge>
  )
}

/** One question in list mode: text, choices (correct one in green), tags and actions. */
function QuestionItem({ q, checked, onToggle, onEdit, showPath }) {
  const duplicate = useDuplicateQuestion()
  const remove = useDeleteQuestion()
  return (
    <li className="flex gap-2 px-4 py-4 md:px-6">
      <label className="-my-1 flex size-11 shrink-0 cursor-pointer items-start justify-center pt-1.5">
        <input type="checkbox" className="size-5 accent-primary" checked={checked} onChange={onToggle} aria-label="Chọn câu hỏi" />
      </label>
      <div className="min-w-0 flex-1">
        <button type="button" className="w-full text-left" onClick={onEdit}>
          <p className="text-sm font-semibold whitespace-pre-line text-ink">{q.content}</p>
          <ul className="mt-2 grid grid-cols-1 gap-1 text-sm sm:grid-cols-2">
            {q.choices.map((c, i) => (
              <li
                key={c.id}
                className={`flex items-start gap-2 rounded-lg px-2 py-1 ${c.correct ? 'bg-success/10 font-semibold text-success' : 'text-ink-muted'}`}
              >
                <span className="shrink-0 font-bold">{choiceLetter(i)}.</span>
                <span className="min-w-0 break-words">{c.content}</span>
                {c.correct && <CheckCircle2 className="ml-auto size-4 shrink-0" strokeWidth={2} aria-label="Đáp án đúng" />}
              </li>
            ))}
          </ul>
        </button>
        <div className="mt-2 flex flex-wrap items-center gap-1.5">
          {!q.hasAnswer && (
            <Badge tone="accent">
              <TriangleAlert className="size-3.5" strokeWidth={2} /> Thiếu đáp án
            </Badge>
          )}
          <Badge>{DIFFICULTY[q.difficultyLevel]}</Badge>
          {showPath && <Badge tone="primary">{q.partitionPath ?? 'Chưa phân vùng'}</Badge>}
          {q.gradeLevel && <Badge>{q.gradeLevel}</Badge>}
          {q.questionSource && <Badge>{q.questionSource}</Badge>}
          <UsageBadge usage={q.usage} />
          <span className="ml-auto flex gap-1">
            <Button variant="ghost" size="icon" aria-label="Sửa câu hỏi" onClick={onEdit}>
              <Pencil className="size-4" strokeWidth={1.5} />
            </Button>
            <Button
              variant="ghost"
              size="icon"
              aria-label="Nhân bản câu hỏi"
              onClick={() => duplicate.mutate(q.id, { onSuccess: () => toast.success('Đã nhân bản câu hỏi'), onError: fail })}
            >
              <Copy className="size-4" strokeWidth={1.5} />
            </Button>
            <Button
              variant="danger-ghost"
              size="icon"
              aria-label="Xoá câu hỏi"
              onClick={() =>
                window.confirm('Xoá câu hỏi khỏi ngân hàng? Bài thi đã tạo vẫn giữ câu hỏi.') &&
                remove.mutate(q.id, { onSuccess: () => toast.success('Đã xoá câu hỏi'), onError: fail })
              }
            >
              <Trash2 className="size-4" strokeWidth={1.5} />
            </Button>
          </span>
        </div>
      </div>
    </li>
  )
}

/** Quick answer-key mode: one row per question with letter buttons; a click saves the correct choice. */
function AnswerKeyRow({ q, index }) {
  const setAnswer = useSetAnswer()
  const regrade = useRegradeQuestion()
  const pick = (choice) => {
    if (choice.correct) return
    setAnswer.mutate(
      { id: q.id, choiceId: choice.id },
      { onSuccess: (saved) => q.hasAnswer && offerRegrade(saved, regrade), onError: fail },
    )
  }
  return (
    <li className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center md:px-6">
      <p className="min-w-0 flex-1 text-sm">
        <span className="font-bold text-ink-muted">{index + 1}. </span>
        <span className="line-clamp-2 inline whitespace-pre-line">{q.content}</span>
      </p>
      <div className="flex shrink-0 flex-wrap gap-1.5" role="radiogroup" aria-label={`Đáp án đúng câu ${index + 1}`}>
        {q.choices.map((c, i) => (
          <button
            key={c.id}
            type="button"
            role="radio"
            aria-checked={c.correct}
            title={c.content}
            disabled={setAnswer.isPending}
            onClick={() => pick(c)}
            className={`inline-flex size-11 items-center justify-center rounded-full border text-sm font-bold transition-colors md:size-10 ${
              c.correct ? 'border-success bg-success text-white' : 'border-line bg-paper text-ink-muted hover:border-primary hover:text-primary'
            }`}
          >
            {choiceLetter(i)}
          </button>
        ))}
        {!q.hasAnswer && <span className="self-center text-xs font-semibold text-accent-strong">Chưa có</span>}
      </div>
    </li>
  )
}

function MoveModal({ count, partitions, onClose, onMove, pending }) {
  const [target, setTarget] = useState('')
  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title={`Chuyển ${count} câu hỏi`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" disabled={pending} onClick={() => onMove(target ? Number(target) : null)}>
            Chuyển
          </Button>
        </>
      }
    >
      <Field label="Tới phân vùng">
        {(id) => (
          <Select id={id} value={target} onChange={(e) => setTarget(e.target.value)}>
            <option value="">Chưa phân vùng</option>
            <PartitionOptions partitions={partitions} />
          </Select>
        )}
      </Field>
    </Modal>
  )
}

function QuestionsPanel({ tree, selected, partition, onAdd }) {
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const [filters, setFilters] = useState({ q: '', difficulty: '', missingAnswer: params.get('missing') === '1' })
  const [mode, setMode] = useState('list')
  const [checked, setChecked] = useState([])
  const [editing, setEditing] = useState(null)
  const [moving, setMoving] = useState(false)
  const move = useBulkMoveQuestions()
  const remove = useDeleteQuestion()
  const questions = useQuestions(compactParams({ ...selectionParams(selected), ...filters, missingAnswer: filters.missingAnswer || undefined }))
  const toggle = (id) => setChecked((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]))
  const title = selected === ALL ? 'Tất cả câu hỏi' : selected === UNASSIGNED ? 'Chưa phân vùng' : partition?.path

  const removeChecked = async () => {
    if (!window.confirm(`Xoá ${checked.length} câu hỏi khỏi ngân hàng?`)) return
    try {
      for (const id of checked) await remove.mutateAsync(id)
      toast.success(`Đã xoá ${checked.length} câu hỏi`)
      setChecked([])
    } catch (e) {
      fail(e)
    }
  }

  return (
    <Card className="min-w-0">
      <CardHeader
        title={title}
        icon={Library}
        subtitle={partition?.subjectName ? `Môn ${partition.subjectName}` : 'Câu hỏi trắc nghiệm một đáp án đúng'}
        actions={
          <Button variant="solid" size="sm" onClick={onAdd}>
            <Plus className="size-4" strokeWidth={2} /> Thêm câu hỏi
          </Button>
        }
      />
      <div className="flex flex-col gap-3 border-b border-line px-4 pb-4 md:px-6">
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-[1fr_12rem]">
          <Input
            icon={Search}
            type="search"
            value={filters.q}
            onChange={(e) => setFilters((f) => ({ ...f, q: e.target.value }))}
            placeholder="Tìm nội dung câu hỏi…"
            aria-label="Tìm câu hỏi"
          />
          <Select value={filters.difficulty} onChange={(e) => setFilters((f) => ({ ...f, difficulty: e.target.value }))} aria-label="Độ khó">
            <option value="">Mọi độ khó</option>
            {Object.entries(DIFFICULTY).map(([v, l]) => (
              <option key={v} value={v}>
                {v} – {l}
              </option>
            ))}
          </Select>
        </div>
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
          <Checkbox
            label="Chỉ câu thiếu đáp án"
            checked={filters.missingAnswer}
            onChange={(e) => setFilters((f) => ({ ...f, missingAnswer: e.target.checked }))}
          />
          <Segmented
            label="Chế độ xem"
            value={mode}
            onChange={setMode}
            options={[
              { value: 'list', label: 'Danh sách', icon: ListChecks },
              { value: 'answers', label: 'Đặt đáp án nhanh', icon: KeyRound },
            ]}
          />
        </div>
      </div>
      {mode === 'list' && checked.length > 0 && (
        <div className="flex flex-col gap-2 border-b border-line bg-primary-soft/60 px-4 py-2.5 text-sm sm:flex-row sm:items-center sm:justify-between md:px-6">
          <span className="font-semibold text-primary">Đã chọn {checked.length} câu</span>
          <span className="flex flex-wrap gap-2">
            <Button variant="ghost" size="xs" onClick={() => setChecked([])}>
              <X className="size-3.5" strokeWidth={2} /> Bỏ chọn
            </Button>
            <Button variant="secondary" size="xs" onClick={() => setMoving(true)}>
              <FolderInput className="size-3.5" strokeWidth={2} /> Chuyển phân vùng
            </Button>
            <Button variant="danger-ghost" size="xs" onClick={removeChecked}>
              <Trash2 className="size-3.5" strokeWidth={2} /> Xoá
            </Button>
            <Button variant="solid" size="xs" onClick={() => navigate('/app/tests/new', { state: { questionIds: checked } })}>
              <FilePlus2 className="size-3.5" strokeWidth={2} /> Tạo bài thi từ các câu này
            </Button>
          </span>
        </div>
      )}
      <div className={`transition-opacity ${questions.isPlaceholderData ? 'opacity-60' : ''}`} aria-busy={questions.isPlaceholderData}>
        <QueryState query={questions}>
          {(list) =>
            list.length === 0 ? (
              <EmptyState
                icon={Library}
                title={filters.missingAnswer ? 'Không còn câu thiếu đáp án' : 'Chưa có câu hỏi ở đây'}
                description="Thêm từng câu, hoặc dán nhanh cả đề từ Word / Google Docs rồi đặt đáp án sau."
                action={
                  <Button size="sm" onClick={onAdd}>
                    Thêm câu hỏi
                  </Button>
                }
              />
            ) : mode === 'answers' ? (
              <>
                <p className="px-4 pt-3 text-xs text-ink-muted md:px-6">
                  Bấm chữ cái để đặt đáp án đúng — lưu ngay. Còn {list.filter((q) => !q.hasAnswer).length}/{list.length} câu thiếu đáp án.
                </p>
                <ol className="divide-y divide-line">
                  {list.map((q, i) => (
                    <AnswerKeyRow key={q.id} q={q} index={i} />
                  ))}
                </ol>
              </>
            ) : (
              <ul className="divide-y divide-line">
                {list.map((q) => (
                  <QuestionItem
                    key={q.id}
                    q={q}
                    showPath={selected === ALL || (partition && q.partitionId !== partition.id)}
                    checked={checked.includes(q.id)}
                    onToggle={() => toggle(q.id)}
                    onEdit={() => setEditing(q)}
                  />
                ))}
              </ul>
            )
          }
        </QueryState>
      </div>
      <QuestionFormModal open={!!editing} question={editing} onClose={() => setEditing(null)} />
      {moving && (
        <MoveModal
          count={checked.length}
          partitions={tree.partitions}
          pending={move.isPending}
          onClose={() => setMoving(false)}
          onMove={(partitionId) =>
            move.mutate(
              { questionIds: checked, partitionId },
              { onSuccess: () => (toast.success('Đã chuyển câu hỏi'), setMoving(false), setChecked([])), onError: fail },
            )
          }
        />
      )}
    </Card>
  )
}

export default function QuestionBankPage() {
  const partitions = usePartitions()
  const [selected, setSelected] = useState(ALL)
  const [adding, setAdding] = useState(false)
  const [importMode, setImportMode] = useState(null) // null | 'paste' | 'scan'
  const [partitionForm, setPartitionForm] = useState(null) // { partition } | { parentId }
  const [deleting, setDeleting] = useState(null)
  const tree = partitions.data
  const partition = tree?.partitions.find((p) => p.id === selected)
  const currentPartitionId = typeof selected === 'number' ? selected : undefined

  return (
    <>
      <PageHeader
        title="Ngân hàng đề"
        description="Chia câu hỏi theo phân vùng (môn, chương, dạng bài), đặt đáp án đúng cho từng câu để hệ thống tự chấm, rồi tạo bài thi từ đây."
        actions={
          <>
            <Button variant="secondary" onClick={() => setImportMode('scan')}>
              <ScanText className="size-4" strokeWidth={2} /> Quét ảnh / file
            </Button>
            <Button variant="secondary" onClick={() => setImportMode('paste')}>
              <ClipboardPaste className="size-4" strokeWidth={2} /> Dán nhanh nhiều câu
            </Button>
            <Button onClick={() => setAdding(true)}>
              <Plus className="size-4" strokeWidth={2} /> Thêm câu hỏi
            </Button>
          </>
        }
      />
      <QueryState query={partitions}>
        {(t) => (
          <>
            <Reveal variant="app" className="mb-6 grid grid-cols-1 gap-4 sm:grid-cols-3">
              <StatCard label="Tổng số câu hỏi" value={t.totalQuestionCount} icon={Library} tone="primary" hint="Trắc nghiệm một đáp án đúng" />
              <StatCard
                label="Câu thiếu đáp án"
                value={t.totalMissingAnswerCount}
                icon={TriangleAlert}
                tone={t.totalMissingAnswerCount ? 'accent' : 'success'}
                hint={t.totalMissingAnswerCount ? 'Đặt đáp án để đưa vào bài thi' : 'Mọi câu đã có đáp án'}
              />
              <StatCard label="Phân vùng" value={t.partitions.length} icon={FolderTree} tone="info" hint="Tối đa 5 cấp lồng nhau" />
            </Reveal>
            <Reveal variant="app" className="grid grid-cols-1 gap-5 lg:grid-cols-[18rem_minmax(0,1fr)]">
              <Card className="self-start lg:sticky lg:top-20">
                <CardHeader
                  title="Phân vùng"
                  icon={FolderTree}
                  actions={
                    <Button variant="soft" size="icon" aria-label="Tạo phân vùng cấp 1" onClick={() => setPartitionForm({})}>
                      <FolderPlus className="size-4" strokeWidth={1.75} />
                    </Button>
                  }
                />
                <div className="max-h-72 overflow-y-auto px-3 pb-3 lg:max-h-[60vh]">
                  {t.partitions.length === 0 && (
                    <p className="px-2 pb-2 text-sm text-ink-muted">Chưa có phân vùng. Tạo phân vùng đầu tiên, VD: "Toán 6".</p>
                  )}
                  <PartitionTree tree={t} selected={selected} onSelect={setSelected} />
                </div>
                {partition && (
                  <div className="flex flex-wrap gap-1.5 border-t border-line px-3 py-3">
                    <Button variant="ghost" size="xs" disabled={partition.depth >= 5} onClick={() => setPartitionForm({ parentId: partition.id })}>
                      <FolderPlus className="size-3.5" strokeWidth={2} /> Phân vùng con
                    </Button>
                    <Button variant="ghost" size="xs" onClick={() => setPartitionForm({ partition })}>
                      <Pencil className="size-3.5" strokeWidth={2} /> Sửa / chuyển
                    </Button>
                    <Button variant="danger-ghost" size="xs" onClick={() => setDeleting(partition)}>
                      <Trash2 className="size-3.5" strokeWidth={2} /> Xoá
                    </Button>
                  </div>
                )}
              </Card>
              <QuestionsPanel key={selected} tree={t} selected={selected} partition={partition} onAdd={() => setAdding(true)} />
            </Reveal>
          </>
        )}
      </QueryState>
      <QuestionFormModal open={adding} partitionId={currentPartitionId} onClose={() => setAdding(false)} />
      <PasteImportModal
        open={!!importMode}
        scan={importMode === 'scan'}
        partitionId={currentPartitionId}
        onClose={() => setImportMode(null)}
      />
      <PartitionModal
        open={!!partitionForm}
        partition={partitionForm?.partition}
        parentId={partitionForm?.parentId}
        partitions={tree?.partitions ?? []}
        onClose={() => setPartitionForm(null)}
        onSaved={(saved) => setSelected(saved.id)}
      />
      <DeletePartitionModal
        partition={deleting}
        partitions={tree?.partitions ?? []}
        onClose={() => setDeleting(null)}
        onDeleted={() => setSelected(ALL)}
      />
    </>
  )
}
