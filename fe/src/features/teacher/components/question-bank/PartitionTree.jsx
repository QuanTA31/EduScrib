import { Folder, FolderOpen, Inbox, Library } from 'lucide-react'

import { ALL, UNASSIGNED } from './partitionSelection.js'

function Row({ active, depth = 0, icon: Icon, label, count, missing, onClick }) {
  return (
    <li>
      <button
        type="button"
        onClick={onClick}
        aria-current={active ? 'true' : undefined}
        style={{ paddingLeft: `${0.75 + depth * 0.875}rem` }}
        className={`flex min-h-11 w-full items-center gap-2 rounded-xl pr-3 text-left text-sm transition-colors md:min-h-10 ${
          active ? 'bg-primary-soft font-semibold text-primary' : 'text-ink hover:bg-app'
        }`}
      >
        <Icon className={`size-4 shrink-0 ${active ? 'text-primary' : 'text-ink-muted'}`} strokeWidth={1.75} aria-hidden="true" />
        <span className="min-w-0 flex-1 truncate">{label}</span>
        {missing > 0 && (
          <span className="size-2 shrink-0 rounded-full bg-accent" title={`${missing} câu thiếu đáp án`} aria-label={`${missing} câu thiếu đáp án`} />
        )}
        <span className={`shrink-0 text-xs tabular-nums ${active ? 'text-primary' : 'text-ink-muted'}`}>{count}</span>
      </button>
    </li>
  )
}

/**
 * Folder tree of the question bank (already in depth-first order from the API). Counts include sub-partitions; an
 * orange dot marks partitions with questions still missing their answer key.
 */
export default function PartitionTree({ tree, selected, onSelect, showAll = true, showUnassigned = true }) {
  return (
    <ul className="flex flex-col gap-0.5" aria-label="Phân vùng ngân hàng đề">
      {showAll && (
        <Row
          active={selected === ALL}
          icon={Library}
          label="Tất cả câu hỏi"
          count={tree.totalQuestionCount}
          missing={tree.totalMissingAnswerCount}
          onClick={() => onSelect(ALL)}
        />
      )}
      {tree.partitions.map((p) => (
        <Row
          key={p.id}
          active={selected === p.id}
          depth={p.depth - (showAll ? 0 : 1)}
          icon={selected === p.id ? FolderOpen : Folder}
          label={p.name}
          count={p.totalQuestionCount}
          missing={p.missingAnswerCount}
          onClick={() => onSelect(p.id)}
        />
      ))}
      {showUnassigned && (tree.unassignedCount > 0 || selected === UNASSIGNED) && (
        <Row
          active={selected === UNASSIGNED}
          icon={Inbox}
          label="Chưa phân vùng"
          count={tree.unassignedCount}
          missing={tree.unassignedMissingAnswerCount}
          onClick={() => onSelect(UNASSIGNED)}
        />
      )}
    </ul>
  )
}

/** `<option>` list of partitions with indentation, for Select inputs. */
export function PartitionOptions({ partitions, exclude = [] }) {
  return partitions
    .filter((p) => !exclude.includes(p.id))
    .map((p) => (
      <option key={p.id} value={p.id}>
        {'  '.repeat(p.depth - 1)}
        {p.depth > 1 ? '└ ' : ''}
        {p.name}
      </option>
    ))
}
