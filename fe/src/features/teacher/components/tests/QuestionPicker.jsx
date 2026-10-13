import { useState } from 'react'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { CheckCheck, Dices, Hand, Library, Plus, Search, Trash2, TriangleAlert } from 'lucide-react'
import Button from '../../../../components/ui/Button.jsx'
import Badge from '../../../../components/ui/Badge.jsx'
import Segmented from '../../../../components/ui/Segmented.jsx'
import { Checkbox, Input, Select } from '../../../../components/ui/Field.jsx'
import { EmptyState, QueryState } from '../../../../components/ui/Feedback.jsx'
import PartitionTree, { PartitionOptions } from '../question-bank/PartitionTree.jsx'
import { ALL, selectionParams } from '../question-bank/partitionSelection.js'
import { usePartitions, useQuestions, useRandomPick } from '../../api.js'
import { errorMessage } from '../../../../lib/api.js'
import { DIFFICULTY } from '../../../../lib/labels.js'
import { compactParams } from '../../../../lib/format.js'

/** Hand-picking: partition tree + questions of the selected partition with checkboxes. */
function HandPick({ tree, paper }) {
  const [selected, setSelected] = useState(ALL)
  const [keyword, setKeyword] = useState('')
  const questions = useQuestions(compactParams({ ...selectionParams(selected), q: keyword }))
  const pickedIds = new Set(paper.items.map((i) => i.question.id))
  const toggle = (q) => (pickedIds.has(q.id) ? paper.remove(q.id) : paper.add([q]))

  return (
    <div className="grid grid-cols-1 gap-4 lg:grid-cols-[16rem_minmax(0,1fr)]">
      <div className="max-h-64 overflow-y-auto rounded-2xl bg-[#f8fafc] p-2 lg:max-h-[28rem]">
        <PartitionTree tree={tree} selected={selected} onSelect={setSelected} />
      </div>
      <div className="flex min-w-0 flex-col gap-3">
        <Input
          icon={Search}
          type="search"
          value={keyword}
          onChange={(e) => setKeyword(e.target.value)}
          placeholder="Tìm nội dung câu hỏi…"
          aria-label="Tìm câu hỏi trong ngân hàng"
        />
        <QueryState query={questions}>
          {(list) => {
            const fresh = list.filter((q) => !pickedIds.has(q.id) && q.hasAnswer)
            return list.length === 0 ? (
              <EmptyState
                icon={Library}
                title="Không có câu hỏi"
                description="Thêm câu hỏi vào phân vùng này trong Ngân hàng đề."
                action={
                  <Button size="sm" variant="secondary" to="/app/question-bank">
                    Mở Ngân hàng đề
                  </Button>
                }
              />
            ) : (
              <>
                <div className="flex flex-wrap items-center justify-between gap-2 text-sm">
                  <span className="text-ink-muted">{list.length} câu trong phân vùng</span>
                  <Button
                    variant="soft"
                    size="xs"
                    disabled={!fresh.length}
                    onClick={() => toast.success(`Đã thêm ${paper.add(fresh)} câu vào đề`)}
                  >
                    <CheckCheck className="size-3.5" strokeWidth={2} /> Chọn tất cả câu có đáp án ({fresh.length})
                  </Button>
                </div>
                <ul className="flex max-h-[28rem] flex-col gap-2 overflow-y-auto pr-1">
                  {list.map((q) => {
                    const picked = pickedIds.has(q.id)
                    return (
                      <li key={q.id}>
                        <label
                          className={`flex cursor-pointer items-start gap-3 rounded-2xl border p-3 text-sm transition-colors ${
                            picked ? 'border-primary bg-primary-soft/60' : 'border-line hover:bg-app'
                          }`}
                        >
                          <input type="checkbox" className="mt-0.5 size-5 shrink-0 accent-primary" checked={picked} onChange={() => toggle(q)} />
                          <span className="min-w-0 flex-1">
                            <span className="line-clamp-3 font-medium whitespace-pre-line text-ink">{q.content}</span>
                            <span className="mt-1.5 flex flex-wrap gap-1">
                              <Badge>{DIFFICULTY[q.difficultyLevel]}</Badge>
                              {selected === ALL && <Badge tone="primary">{q.partitionPath ?? 'Chưa phân vùng'}</Badge>}
                              {!q.hasAnswer && (
                                <Badge tone="accent">
                                  <TriangleAlert className="size-3.5" strokeWidth={2} /> Thiếu đáp án
                                </Badge>
                              )}
                            </span>
                          </span>
                        </label>
                      </li>
                    )
                  })}
                </ul>
              </>
            )
          }}
        </QueryState>
      </div>
    </div>
  )
}

/** Random rules: partition (with sub-partitions) × difficulty × number of questions, picked on demand. */
function RandomPick({ tree, paper, rules, setRules }) {
  const pick = useRandomPick()
  const [shortages, setShortages] = useState([])
  const set = (i, patch) => setRules(rules.map((r, j) => (j === i ? { ...r, ...patch } : r)))
  const valid = rules.filter((r) => r.partitionId && Number(r.questionCount) > 0)

  const run = () =>
    pick.mutate(
      {
        rules: valid.map((r) => ({
          partitionId: Number(r.partitionId),
          includeChildren: r.includeChildren,
          difficultyLevel: r.difficultyLevel ? Number(r.difficultyLevel) : null,
          questionCount: Number(r.questionCount),
        })),
        excludeQuestionIds: paper.items.map((i) => i.question.id),
      },
      {
        onSuccess: (r) => {
          setShortages(r.shortages)
          const added = paper.add(r.questions)
          if (added) toast.success(`Đã bốc ${added} câu ngẫu nhiên vào đề`)
          else toast.error('Không còn câu phù hợp để bốc thêm')
        },
        onError: (e) => toast.error(errorMessage(e)),
      },
    )

  if (!tree.partitions.length) {
    return (
      <EmptyState
        icon={Dices}
        title="Chưa có phân vùng"
        description="Tạo phân vùng và thêm câu hỏi trong Ngân hàng đề để bốc câu ngẫu nhiên."
        action={
          <Button size="sm" variant="secondary" to="/app/question-bank">
            Mở Ngân hàng đề
          </Button>
        }
      />
    )
  }
  return (
    <div className="flex flex-col gap-3">
      <p className="text-sm text-ink-muted">
        Mỗi dòng bốc ngẫu nhiên N câu <b className="text-ink">đã có đáp án</b> trong một phân vùng; không trùng câu đã có trong đề. Bấm lại để
        bốc thêm.
      </p>
      {rules.map((r, i) => (
        <div key={i} className="grid grid-cols-1 gap-2 rounded-2xl bg-[#f1f5f9] p-3 sm:grid-cols-[minmax(0,1fr)_10rem_6rem_auto] sm:items-center">
          <Select value={r.partitionId} onChange={(e) => set(i, { partitionId: e.target.value })} aria-label="Phân vùng">
            <option value="">— Chọn phân vùng —</option>
            <PartitionOptions partitions={tree.partitions} />
          </Select>
          <Select value={r.difficultyLevel} onChange={(e) => set(i, { difficultyLevel: e.target.value })} aria-label="Độ khó">
            <option value="">Mọi độ khó</option>
            {Object.entries(DIFFICULTY).map(([v, l]) => (
              <option key={v} value={v}>
                {l}
              </option>
            ))}
          </Select>
          <Input
            type="number"
            min="1"
            max="200"
            value={r.questionCount}
            onChange={(e) => set(i, { questionCount: e.target.value })}
            aria-label="Số câu"
          />
          <Button variant="danger-ghost" size="icon" aria-label="Xoá dòng" onClick={() => setRules(rules.filter((_, j) => j !== i))}>
            <Trash2 className="size-4" strokeWidth={1.5} />
          </Button>
          <Checkbox
            className="sm:col-span-4"
            label="Gồm cả phân vùng con"
            checked={r.includeChildren}
            onChange={(e) => set(i, { includeChildren: e.target.checked })}
          />
        </div>
      ))}
      <div className="flex flex-wrap gap-2">
        <Button
          variant="ghost"
          size="sm"
          onClick={() => setRules([...rules, { partitionId: '', difficultyLevel: '', questionCount: 5, includeChildren: true }])}
        >
          <Plus className="size-4" strokeWidth={1.75} /> Thêm dòng
        </Button>
        <Button variant="solid" size="sm" onClick={run} disabled={!valid.length || pick.isPending}>
          <Dices className="size-4" strokeWidth={1.75} /> Bốc câu
        </Button>
      </div>
      {shortages.length > 0 && (
        <div className="rounded-2xl bg-accent-soft p-3 text-sm text-accent-strong">
          <p className="font-semibold">Ngân hàng chưa đủ câu:</p>
          <ul className="mt-1 list-disc pl-5">
            {shortages.map((s) => (
              <li key={s}>{s}</li>
            ))}
          </ul>
          <Link to="/app/question-bank" className="mt-1 inline-block font-semibold underline">
            Thêm câu trong Ngân hàng đề
          </Link>
        </div>
      )}
    </div>
  )
}

/** Step "Chọn câu hỏi": hand-pick from the bank or pick at random by partition; the paper keeps the chosen list. */
export default function QuestionPicker({ paper, rules, setRules }) {
  const partitions = usePartitions()
  const [mode, setMode] = useState('hand')
  return (
    <div className="flex flex-col gap-4">
      <Segmented
        label="Cách chọn câu"
        value={mode}
        onChange={setMode}
        options={[
          { value: 'hand', label: 'Chọn từ ngân hàng', icon: Hand },
          { value: 'random', label: 'Lấy ngẫu nhiên', icon: Dices },
        ]}
      />
      <QueryState query={partitions}>
        {(tree) =>
          mode === 'hand' ? <HandPick tree={tree} paper={paper} /> : <RandomPick tree={tree} paper={paper} rules={rules} setRules={setRules} />
        }
      </QueryState>
    </div>
  )
}
