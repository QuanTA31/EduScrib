import { useState } from 'react'
import { toast } from 'sonner'
import { Check, Plus, Trash2 } from 'lucide-react'
import Modal from '../../../../components/ui/Modal.jsx'
import Button from '../../../../components/ui/Button.jsx'
import { Field, Input, Select, Textarea } from '../../../../components/ui/Field.jsx'
import { usePartitions, useRegradeQuestion, useSaveQuestion } from '../../api.js'
import { errorMessage } from '../../../../lib/api.js'
import { DIFFICULTY } from '../../../../lib/labels.js'
import { choiceLetter } from '../../../../lib/format.js'
import { PartitionOptions } from '../question-bank/PartitionTree.jsx'
import { offerRegrade } from '../question-bank/offerRegrade.js'

const MIN_CHOICES = 2
const MAX_CHOICES = 6

const initial = (question, partitionId) =>
  question
    ? {
        partitionId: String(question.partitionId ?? ''),
        content: question.content,
        difficultyLevel: question.difficultyLevel,
        explanation: question.explanation ?? '',
        gradeLevel: question.gradeLevel ?? '',
        questionSource: question.questionSource ?? '',
        choices: question.choices.map(({ content, correct }) => ({ content, correct })),
      }
    : {
        partitionId: String(partitionId ?? ''),
        content: '',
        difficultyLevel: 2,
        explanation: '',
        gradeLevel: '',
        questionSource: '',
        choices: Array.from({ length: 4 }, () => ({ content: '', correct: false })),
      }

/** Single-choice question form: 2–6 choices, click a letter to mark the correct one (may stay empty for now). */
function QuestionForm({ question, partitionId, onClose }) {
  const [form, setForm] = useState(() => initial(question, partitionId))
  const save = useSaveQuestion()
  const regrade = useRegradeQuestion()
  const partitions = usePartitions()
  const locked = question?.usedInTests // used questions keep the number of choices and need an answer key
  const set = (key, value) => setForm((f) => ({ ...f, [key]: value }))
  const setChoice = (index, patch) => set('choices', form.choices.map((c, i) => (i === index ? { ...c, ...patch } : c)))
  const markCorrect = (index) => set('choices', form.choices.map((c, i) => ({ ...c, correct: i === index ? !c.correct : false })))
  const hasAnswer = form.choices.some((c) => c.correct)
  const filled = form.choices.filter((c) => c.content.trim())

  const submit = (another) => {
    const body = {
      id: question?.id,
      partitionId: form.partitionId ? Number(form.partitionId) : null,
      content: form.content,
      difficultyLevel: Number(form.difficultyLevel),
      explanation: form.explanation.trim() || null,
      gradeLevel: form.gradeLevel.trim() || null,
      questionSource: form.questionSource.trim() || null,
      choices: locked ? form.choices : filled,
    }
    const oldKey = question?.choices.findIndex((c) => c.correct)
    const newKey = form.choices.findIndex((c) => c.correct)
    save.mutate(body, {
      onSuccess: (saved) => {
        toast.success(question ? 'Đã lưu câu hỏi' : hasAnswer ? 'Đã thêm câu hỏi vào ngân hàng' : 'Đã thêm câu hỏi (chưa có đáp án đúng)')
        if (question && oldKey !== newKey) offerRegrade(saved, regrade)
        if (another) setForm((f) => ({ ...initial(null, f.partitionId), difficultyLevel: f.difficultyLevel }))
        else onClose()
      },
      onError: (e) => toast.error(errorMessage(e)),
    })
  }

  const canSave = form.content.trim() && (locked ? form.choices.every((c) => c.content.trim()) && hasAnswer : filled.length >= MIN_CHOICES)

  return (
    <Modal
      open
      onClose={onClose}
      size="lg"
      title={question ? 'Sửa câu hỏi' : 'Thêm câu hỏi trắc nghiệm'}
      subtitle={
        locked
          ? 'Câu hỏi đã dùng trong bài thi: sửa được nội dung và đáp án đúng, không thêm/bớt phương án (hãy nhân bản câu nếu cần).'
          : 'Bấm vào chữ cái để chọn đáp án đúng. Có thể để trống và đặt đáp án sau — câu thiếu đáp án chưa đưa vào bài thi phát hành được.'
      }
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          {!question && (
            <Button variant="soft" onClick={() => submit(true)} disabled={save.isPending || !canSave}>
              Lưu & thêm câu tiếp
            </Button>
          )}
          <Button variant="solid" onClick={() => submit(false)} disabled={save.isPending || !canSave}>
            Lưu câu hỏi
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <Field label="Phân vùng">
            {(id) => (
              <Select id={id} value={form.partitionId} onChange={(e) => set('partitionId', e.target.value)}>
                <option value="">Chưa phân vùng</option>
                <PartitionOptions partitions={partitions.data?.partitions ?? []} />
              </Select>
            )}
          </Field>
          <Field label="Độ khó">
            {(id) => (
              <Select id={id} value={form.difficultyLevel} onChange={(e) => set('difficultyLevel', e.target.value)}>
                {Object.entries(DIFFICULTY).map(([value, label]) => (
                  <option key={value} value={value}>
                    {value} – {label}
                  </option>
                ))}
              </Select>
            )}
          </Field>
        </div>
        <Field label="Nội dung câu hỏi" required>
          {(id) => <Textarea id={id} rows={3} autoFocus value={form.content} onChange={(e) => set('content', e.target.value)} />}
        </Field>

        <fieldset className="flex flex-col gap-2">
          <legend className="mb-1 text-sm font-semibold text-ink">
            Phương án{' '}
            <span className="font-normal text-ink-muted">
              — {hasAnswer ? `đáp án đúng: ${choiceLetter(form.choices.findIndex((c) => c.correct))}` : 'chưa chọn đáp án đúng'}
            </span>
          </legend>
          {form.choices.map((choice, i) => (
            <div key={i} className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => markCorrect(i)}
                aria-pressed={choice.correct}
                aria-label={`Chọn ${choiceLetter(i)} là đáp án đúng`}
                className={`inline-flex size-11 shrink-0 items-center justify-center rounded-full border text-sm font-bold transition-colors md:size-10 ${
                  choice.correct ? 'border-success bg-success text-white' : 'border-line text-ink-muted hover:border-primary hover:text-primary'
                }`}
              >
                {choice.correct ? <Check className="size-4" strokeWidth={2.5} /> : choiceLetter(i)}
              </button>
              <Input
                value={choice.content}
                onChange={(e) => setChoice(i, { content: e.target.value })}
                aria-label={`Phương án ${choiceLetter(i)}`}
                placeholder={`Phương án ${choiceLetter(i)}`}
              />
              {!locked && form.choices.length > MIN_CHOICES && (
                <Button
                  variant="danger-ghost"
                  size="icon"
                  aria-label={`Xoá phương án ${choiceLetter(i)}`}
                  onClick={() => set('choices', form.choices.filter((_, j) => j !== i))}
                >
                  <Trash2 className="size-4" strokeWidth={1.5} />
                </Button>
              )}
            </div>
          ))}
          {!locked && form.choices.length < MAX_CHOICES && (
            <Button
              variant="ghost"
              size="sm"
              className="self-start"
              onClick={() => set('choices', [...form.choices, { content: '', correct: false }])}
            >
              <Plus className="size-4" strokeWidth={1.5} /> Thêm phương án
            </Button>
          )}
        </fieldset>

        <Field label="Lời giải / giải thích" hint="Hiện cho học viên khi bài thi cho xem đáp án">
          {(id) => <Textarea id={id} rows={2} value={form.explanation} onChange={(e) => set('explanation', e.target.value)} />}
        </Field>
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <Field label="Khối lớp" hint="VD: Lớp 6, IELTS 5.5">
            {(id) => <Input id={id} maxLength={50} value={form.gradeLevel} onChange={(e) => set('gradeLevel', e.target.value)} />}
          </Field>
          <Field label="Nguồn câu hỏi" hint="VD: SGK Toán 6, đề HK1 2025">
            {(id) => <Input id={id} maxLength={200} value={form.questionSource} onChange={(e) => set('questionSource', e.target.value)} />}
          </Field>
        </div>
      </div>
    </Modal>
  )
}

export default function QuestionFormModal({ open, question, partitionId, onClose }) {
  if (!open) return null
  return <QuestionForm key={question?.id ?? `new-${partitionId ?? ''}`} question={question} partitionId={partitionId} onClose={onClose} />
}
