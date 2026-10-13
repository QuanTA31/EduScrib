import { ArrowDown, ArrowUp, CheckCircle2, FileQuestion, Scale, Trash2, TriangleAlert } from 'lucide-react'
import Button from '../../../../components/ui/Button.jsx'
import Badge from '../../../../components/ui/Badge.jsx'
import { Input } from '../../../../components/ui/Field.jsx'
import { EmptyState } from '../../../../components/ui/Feedback.jsx'
import { choiceLetter, points as fmt } from '../../../../lib/format.js'
import { DEFAULT_TOTAL } from './useTestPaper.js'

/** Summary line above the paper: question count, total points, missing answer keys. */
export function PaperSummary({ paper, editable }) {
  return (
    <div className="flex flex-col gap-3 rounded-2xl bg-[#f1f5f9] p-4 sm:flex-row sm:items-center sm:justify-between">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span className="font-bold text-ink">{paper.items.length} câu</span>
        <span className="text-ink-muted">·</span>
        <span className={`font-bold ${paper.total === DEFAULT_TOTAL ? 'text-ink' : 'text-accent-strong'}`}>Tổng {fmt(paper.total)} điểm</span>
        {paper.total !== DEFAULT_TOTAL && paper.items.length > 0 && (
          <span className="text-xs text-ink-muted">(điểm vẫn quy về thang 10 khi chấm)</span>
        )}
        {paper.missingAnswers > 0 && (
          <Badge tone="accent">
            <TriangleAlert className="size-3.5" strokeWidth={2} /> {paper.missingAnswers} câu thiếu đáp án — chưa phát hành được
          </Badge>
        )}
      </div>
      {editable && paper.items.length > 0 && (
        <Button variant="secondary" size="sm" onClick={paper.shareEqually}>
          <Scale className="size-4" strokeWidth={1.75} /> Chia đều {DEFAULT_TOTAL} điểm
        </Button>
      )}
    </div>
  )
}

/**
 * The test paper as students will see it (numbered questions, choices A–F) with the correct choice in green for the
 * teacher; when editable: reorder, remove and per-question points.
 */
export default function PaperEditor({ paper, editable = true, emptyAction }) {
  if (!paper.items.length) {
    return <EmptyState icon={FileQuestion} title="Đề chưa có câu hỏi" description="Chọn câu từ ngân hàng hoặc bốc ngẫu nhiên theo phân vùng." action={emptyAction} />
  }
  return (
    <ol className="flex flex-col gap-3">
      {paper.items.map((item, i) => {
        const q = item.question
        return (
          <li key={q.id} className="rounded-2xl border border-line bg-paper p-4">
            <div className="flex flex-col gap-3 sm:flex-row sm:items-start">
              <div className="min-w-0 flex-1">
                <p className="text-sm font-semibold whitespace-pre-line text-ink">
                  <span className="text-primary">Câu {i + 1}.</span> {q.content}
                </p>
                <ul className="mt-2 grid grid-cols-1 gap-1 text-sm sm:grid-cols-2">
                  {q.choices.map((c, ci) => (
                    <li
                      key={c.id}
                      className={`flex items-start gap-2 rounded-lg px-2 py-1 ${c.correct ? 'bg-success/10 font-semibold text-success' : 'text-ink-muted'}`}
                    >
                      <span className="shrink-0 font-bold">{choiceLetter(ci)}.</span>
                      <span className="min-w-0 break-words">{c.content}</span>
                      {c.correct && <CheckCircle2 className="ml-auto size-4 shrink-0" strokeWidth={2} aria-label="Đáp án đúng" />}
                    </li>
                  ))}
                </ul>
                <div className="mt-2 flex flex-wrap gap-1">
                  {q.partitionPath && <Badge tone="primary">{q.partitionPath}</Badge>}
                  {!q.hasAnswer && (
                    <Badge tone="accent">
                      <TriangleAlert className="size-3.5" strokeWidth={2} /> Thiếu đáp án
                    </Badge>
                  )}
                </div>
              </div>
              <div className="flex shrink-0 items-center gap-1 sm:flex-col sm:items-end">
                <div className="flex items-center gap-1.5">
                  {editable ? (
                    <div className="w-24">
                      <Input
                        type="number"
                        min="0.01"
                        step="0.25"
                        inputMode="decimal"
                        value={item.points}
                        onChange={(e) => paper.setPoints(i, e.target.value)}
                        aria-label={`Điểm câu ${i + 1}`}
                      />
                    </div>
                  ) : (
                    <span className="text-sm font-bold text-ink">{fmt(item.points)}</span>
                  )}
                  <span className="text-xs text-ink-muted">điểm</span>
                </div>
                {editable && (
                  <div className="ml-auto flex gap-0.5 sm:ml-0">
                    <Button variant="ghost" size="icon" aria-label={`Đưa câu ${i + 1} lên`} disabled={i === 0} onClick={() => paper.move(i, -1)}>
                      <ArrowUp className="size-4" strokeWidth={1.5} />
                    </Button>
                    <Button
                      variant="ghost"
                      size="icon"
                      aria-label={`Đưa câu ${i + 1} xuống`}
                      disabled={i === paper.items.length - 1}
                      onClick={() => paper.move(i, 1)}
                    >
                      <ArrowDown className="size-4" strokeWidth={1.5} />
                    </Button>
                    <Button variant="danger-ghost" size="icon" aria-label={`Bỏ câu ${i + 1} khỏi đề`} onClick={() => paper.remove(q.id)}>
                      <Trash2 className="size-4" strokeWidth={1.5} />
                    </Button>
                  </div>
                )}
              </div>
            </div>
          </li>
        )
      })}
    </ol>
  )
}
