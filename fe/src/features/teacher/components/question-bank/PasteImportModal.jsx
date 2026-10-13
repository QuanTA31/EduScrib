import { useState } from 'react'
import { toast } from 'sonner'
import { AlertTriangle, ArrowLeft, Check, Trash2 } from 'lucide-react'
import Modal from '../../../../components/ui/Modal.jsx'
import Button from '../../../../components/ui/Button.jsx'
import Badge from '../../../../components/ui/Badge.jsx'
import { Field, Select, Textarea } from '../../../../components/ui/Field.jsx'
import { useBulkCreateQuestions, useParseQuestionText, usePartitions } from '../../api.js'
import { errorMessage } from '../../../../lib/api.js'
import { choiceLetter } from '../../../../lib/format.js'
import { PartitionOptions } from './PartitionTree.jsx'
import ScanTextPanel from './ScanTextPanel.jsx'

const MAX_TEXT_CHARS = 200000

const SAMPLE = `Câu 1. Phân số nào bằng 1/2?
A. 2/4    B. 2/3    C. 3/5    D. 1/3
Đáp án: A
Lời giải: nhân cả tử và mẫu với 2.

Câu 2: (-5) + 8 = ?
A. -3
*B. 3
C. 13
D. -13`

// Warnings that block saving (the "no answer yet" note does not)
const blocking = (q) => q.choices.length < 2 || q.choices.length > 6 || !q.content.trim() || q.choices.some((c) => !c.content.trim())

/** Paste many questions as text → preview (fix answers, drop wrong items) → save into one partition. */
function PasteImport({ partitionId, scan, onClose }) {
  const partitions = usePartitions()
  const parse = useParseQuestionText()
  const bulk = useBulkCreateQuestions()
  const [text, setText] = useState('')
  const [target, setTarget] = useState(String(partitionId ?? ''))
  const [items, setItems] = useState(null) // parsed questions under review
  const [scanBusy, setScanBusy] = useState(false)
  const tooLong = text.length > MAX_TEXT_CHARS

  /** Appends scanned text after what is already typed (blank line between chunks). */
  const appendText = (chunk) => setText((t) => (t.trim() ? `${t.replace(/\s+$/, '')}

${chunk}` : chunk))

  const analyse = () =>
    parse.mutate(text, {
      onSuccess: (list) => (list.length ? setItems(list) : toast.error('Không nhận ra câu hỏi nào. Kiểm tra lại định dạng.')),
      onError: (e) => toast.error(errorMessage(e)),
    })
  const setCorrect = (qi, ci) =>
    setItems((list) =>
      list.map((q, i) => (i === qi ? { ...q, choices: q.choices.map((c, j) => ({ ...c, correct: j === ci ? !c.correct : false })) } : q)),
    )
  const valid = items?.filter((q) => !blocking(q)) ?? []
  const withoutKey = valid.filter((q) => !q.choices.some((c) => c.correct)).length

  const saveAll = () =>
    bulk.mutate(
      {
        partitionId: target ? Number(target) : null,
        questions: valid.map((q) => ({ content: q.content, explanation: q.explanation, choices: q.choices })),
      },
      {
        onSuccess: (saved) => {
          toast.success(`Đã thêm ${saved.length} câu hỏi${withoutKey ? `, ${withoutKey} câu cần đặt đáp án` : ''}`)
          onClose()
        },
        onError: (e) => toast.error(errorMessage(e)),
      },
    )

  return (
    <Modal
      open
      onClose={onClose}
      size="lg"
      title={scan ? 'Quét ảnh / file thành câu hỏi' : 'Dán nhanh nhiều câu hỏi'}
      subtitle={
        items
          ? `Nhận ra ${items.length} câu. Bấm chữ cái để sửa đáp án đúng, bỏ câu sai định dạng rồi lưu.`
          : scan
            ? 'Chọn ảnh, PDF, Word hoặc .txt — chữ được nhận dạng rồi điền vào ô bên dưới. Sửa lỗi nếu có rồi bấm "Phân tích".'
            : 'Dán đề từ Word / Google Docs. Mỗi câu bắt đầu bằng "Câu 1." hoặc "1.", phương án A–F; đáp án ghi "Đáp án: B" hoặc đánh dấu *B.'
      }
      footer={
        items ? (
          <>
            <Button variant="secondary" onClick={() => setItems(null)}>
              <ArrowLeft className="size-4" strokeWidth={1.75} /> Sửa văn bản
            </Button>
            <Button variant="solid" onClick={saveAll} disabled={!valid.length || bulk.isPending}>
              Lưu {valid.length} câu vào ngân hàng
            </Button>
          </>
        ) : (
          <>
            <Button variant="secondary" onClick={onClose}>
              Huỷ
            </Button>
            <Button variant="solid" onClick={analyse} disabled={!text.trim() || tooLong || scanBusy || parse.isPending}>
              Phân tích
            </Button>
          </>
        )
      }
    >
      {!items ? (
        <div className="flex flex-col gap-4">
          <Field label="Lưu vào phân vùng">
            {(id) => (
              <Select id={id} value={target} onChange={(e) => setTarget(e.target.value)}>
                <option value="">Chưa phân vùng</option>
                <PartitionOptions partitions={partitions.data?.partitions ?? []} />
              </Select>
            )}
          </Field>
          <ScanTextPanel prominent={scan && !text.trim()} onText={appendText} onBusyChange={setScanBusy} />
          <Field
            label="Nội dung đề"
            hint={tooLong ? 'Dài hơn 200.000 ký tự — hãy chia nhỏ trước khi Phân tích' : 'Tối đa 200 câu mỗi lần'}
          >
            {(id) => (
              <Textarea id={id} rows={12} value={text} placeholder={SAMPLE} onChange={(e) => setText(e.target.value)} className="font-mono text-sm" />
            )}
          </Field>
          <Button variant="ghost" size="sm" className="self-start" disabled={scanBusy} onClick={() => setText(SAMPLE)}>
            Điền ví dụ mẫu
          </Button>
        </div>
      ) : (
        <ol className="flex flex-col gap-3">
          {items.map((q, qi) => {
            const bad = blocking(q)
            return (
              <li key={qi} className={`rounded-2xl p-4 text-sm ${bad ? 'border border-danger/40 bg-danger/5' : 'bg-[#f1f5f9]'}`}>
                <div className="flex items-start justify-between gap-3">
                  <p className="font-semibold whitespace-pre-line">
                    <span className="text-primary">Câu {qi + 1}.</span> {q.content || <em className="text-danger">(trống)</em>}
                  </p>
                  <Button
                    variant="danger-ghost"
                    size="icon"
                    aria-label={`Bỏ câu ${qi + 1}`}
                    onClick={() => setItems((list) => list.filter((_, i) => i !== qi))}
                  >
                    <Trash2 className="size-4" strokeWidth={1.5} />
                  </Button>
                </div>
                <ul className="mt-2 grid grid-cols-1 gap-1.5 sm:grid-cols-2">
                  {q.choices.map((c, ci) => (
                    <li key={ci}>
                      <button
                        type="button"
                        onClick={() => setCorrect(qi, ci)}
                        aria-pressed={c.correct}
                        className={`flex min-h-11 w-full items-center gap-2 rounded-xl border px-2 text-left transition-colors md:min-h-10 ${
                          c.correct ? 'border-success bg-success/10 text-success' : 'border-line bg-paper hover:border-primary'
                        }`}
                      >
                        <span
                          className={`inline-flex size-7 shrink-0 items-center justify-center rounded-full text-xs font-bold ${
                            c.correct ? 'bg-success text-white' : 'bg-[#f1f5f9] text-ink-muted'
                          }`}
                        >
                          {c.correct ? <Check className="size-3.5" strokeWidth={3} /> : choiceLetter(ci)}
                        </span>
                        <span className="min-w-0 break-words">{c.content || <em className="text-danger">(trống)</em>}</span>
                      </button>
                    </li>
                  ))}
                </ul>
                {q.explanation && <p className="mt-2 text-xs text-ink-muted">Lời giải: {q.explanation}</p>}
                {(bad || !q.choices.some((c) => c.correct)) && (
                  <div className="mt-2 flex flex-wrap gap-1.5">
                    {bad ? (
                      q.warnings.map((w) => (
                        <Badge key={w} tone="danger">
                          <AlertTriangle className="size-3.5" strokeWidth={2} /> {w}
                        </Badge>
                      ))
                    ) : (
                      <Badge tone="warning">Chưa có đáp án — bấm chữ cái để chọn, hoặc đặt sau</Badge>
                    )}
                  </div>
                )}
              </li>
            )
          })}
        </ol>
      )}
    </Modal>
  )
}

export default function PasteImportModal({ open, scan, partitionId, onClose }) {
  if (!open) return null
  return <PasteImport partitionId={partitionId} scan={scan} onClose={onClose} />
}
