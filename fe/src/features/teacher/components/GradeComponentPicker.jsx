import { useState } from 'react'
import { toast } from 'sonner'
import Badge from '../../../components/ui/Badge.jsx'
import Button from '../../../components/ui/Button.jsx'
import Chip from '../../../components/ui/Chip.jsx'
import { Field, Input, Select } from '../../../components/ui/Field.jsx'
import { QueryState, SkeletonRows } from '../../../components/ui/Feedback.jsx'
import { GRADE_PERIOD_TYPES } from '../../../lib/labels.js'
import { useGradebook } from '../api.js'

const MAX_COMPONENTS = 10

/** Components whose grading period lies inside [from, to] (ISO strings compare as dates), by period then grade book order. */
function componentsInRange(components, type, from, to) {
  return components
    .filter((c) => c.periodType !== 'NONE' && (!type || c.periodType === type))
    .filter((c) => (!from || c.periodStart >= from) && (!to || c.periodEnd <= to))
    .sort((a, b) => a.periodStart.localeCompare(b.periodStart) || a.displayOrder - b.displayOrder)
    .slice(0, MAX_COMPONENTS)
    .map((c) => c.id)
}

/** "Chọn theo kỳ": picks every component of a period type within a date range in one go. */
function PeriodShortcut({ components, onChange }) {
  const [type, setType] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const apply = () => {
    const ids = componentsInRange(components, type, from, to)
    if (ids.length === 0) toast.info('Không có đầu điểm nào có kỳ nằm trong khoảng này')
    else onChange(ids)
  }
  return (
    <details className="rounded-2xl bg-[#f1f5f9] px-4 py-3">
      <summary className="flex min-h-11 cursor-pointer items-center text-sm font-semibold text-primary">Chọn theo kỳ</summary>
      <div className="mt-2 grid gap-3 sm:grid-cols-3">
        <Field label="Loại kỳ">
          {(id) => (
            <Select id={id} value={type} onChange={(e) => setType(e.target.value)}>
              <option value="">Mọi loại</option>
              {Object.entries(GRADE_PERIOD_TYPES)
                .filter(([value]) => value !== 'NONE')
                .map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
            </Select>
          )}
        </Field>
        <Field label="Từ ngày">{(id) => <Input id={id} type="date" value={from} onChange={(e) => setFrom(e.target.value)} />}</Field>
        <Field label="Đến ngày">{(id) => <Input id={id} type="date" value={to} onChange={(e) => setTo(e.target.value)} />}</Field>
      </div>
      <Button variant="secondary" size="sm" className="mt-3" onClick={apply}>
        Chọn
      </Button>
    </details>
  )
}

/**
 * Chooses the grade components of a GRADES report: click order = template columns {{row.component_1}}, {{row.component_2}}…
 * value is the ordered list of component ids; an empty list means "grade book order" on the server.
 */
export default function GradeComponentPicker({ classId, value, onChange }) {
  const book = useGradebook(classId)
  const toggle = (id) => {
    if (value.includes(id)) onChange(value.filter((v) => v !== id))
    else if (value.length >= MAX_COMPONENTS) toast.error('Chọn tối đa 10 đầu điểm')
    else onChange([...value, id])
  }
  return (
    <section className="flex flex-col gap-2">
      <div className="flex items-center justify-between gap-2">
        <h3 className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">Đầu điểm đưa vào báo cáo</h3>
        {value.length > 0 && (
          <Button variant="ghost" size="sm" onClick={() => onChange([])}>
            Bỏ chọn
          </Button>
        )}
      </div>
      <p className="text-sm text-ink-muted">
        Thứ tự bấm = cột {'{{row.component_1}}'}, {'{{row.component_2}}'}… Không chọn = theo thứ tự bảng điểm (tối đa 10).
      </p>
      <QueryState query={book} skeleton={<SkeletonRows rows={2} />}>
        {(data) =>
          data.components.length === 0 ? (
            <p className="text-sm text-ink-muted">Lớp chưa có đầu điểm — báo cáo để trống các cột điểm.</p>
          ) : (
            <div className="flex flex-col gap-3">
              <div className="flex flex-wrap gap-2">
                {data.components.map((c) => {
                  const order = value.indexOf(c.id)
                  return (
                    <Chip key={c.id} active={order >= 0} onClick={() => toggle(c.id)} className="inline-flex items-center gap-1.5">
                      {order >= 0 && (
                        <span className="inline-flex size-5 items-center justify-center rounded-full bg-primary text-xs font-bold text-paper">
                          {order + 1}
                        </span>
                      )}
                      {c.componentName}
                      {c.periodLabel && <Badge tone="info">{c.periodLabel}</Badge>}
                    </Chip>
                  )
                })}
              </div>
              {data.components.some((c) => c.periodType !== 'NONE') && <PeriodShortcut components={data.components} onChange={onChange} />}
            </div>
          )
        }
      </QueryState>
    </section>
  )
}
