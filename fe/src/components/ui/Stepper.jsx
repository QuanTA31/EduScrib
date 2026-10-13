import { Check } from 'lucide-react'

// Numbered steps of a wizard (e.g. Thông tin → Chọn câu → Xem lại). Done steps can be clicked to go back.
export default function Stepper({ steps, current, onStep, className = '' }) {
  return (
    <ol className={`flex items-center gap-2 ${className}`} aria-label="Các bước">
      {steps.map((step, i) => {
        const done = i < current
        const active = i === current
        return (
          <li key={step.label} className="flex min-w-0 flex-1 items-center gap-2">
            <button
              type="button"
              disabled={!done}
              onClick={() => onStep?.(i)}
              aria-current={active ? 'step' : undefined}
              className="flex min-h-11 min-w-0 items-center gap-2 rounded-full text-left disabled:cursor-default"
            >
              <span
                className={`inline-flex size-9 shrink-0 items-center justify-center rounded-full text-sm font-bold transition-colors ${
                  active ? 'bg-primary text-white shadow-glow' : done ? 'bg-primary-soft text-primary' : 'bg-[#eef0f6] text-ink-muted'
                }`}
              >
                {done ? <Check className="size-4" strokeWidth={2.5} /> : i + 1}
              </span>
              <span className={`hidden min-w-0 sm:block ${active ? 'text-ink' : 'text-ink-muted'}`}>
                <span className="block truncate text-sm font-bold">{step.label}</span>
                {step.hint && <span className="block truncate text-xs">{step.hint}</span>}
              </span>
            </button>
            {i < steps.length - 1 && <span className={`h-0.5 flex-1 rounded-full ${done ? 'bg-primary' : 'bg-line'}`} aria-hidden="true" />}
          </li>
        )
      })}
    </ol>
  )
}
