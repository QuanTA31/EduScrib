import { useState } from 'react'
import { ClipboardList, GraduationCap, Hourglass, Lock, MessageSquareText, Trophy } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import RadialProgress from '../../components/ui/RadialProgress.jsx'
import { Card } from '../../components/ui/Card.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useStudentClasses, useStudentGrades } from '../../features/student/api.js'
import PortalFilter from '../../features/student/components/PortalFilter.jsx'
import NoClassState from '../../features/student/components/NoClassState.jsx'
import { matchPortalFilter, usePortalClasses } from '../../features/student/portalFilter.js'
import { score } from '../../lib/format.js'

// Summary for one class: final score (when published) and how many components are published
function ClassSummary({ g }) {
  const published = g.components.filter((c) => c.published).length
  const total = g.components.length
  return (
    <div className="rounded-[28px] bg-gradient-to-br from-primary via-[#5b4ef0] to-[#7c3aed] p-5 text-white shadow-glow md:p-6">
      <div className="flex items-start justify-between gap-4">
        <div className="min-w-0">
          <p className="line-clamp-2 text-lg font-extrabold break-words">{g.className}</p>
          <p className="truncate text-sm text-white/75">{g.teacherName}</p>
          <p className="mt-4 text-xs font-bold tracking-[0.08em] text-white/70 uppercase">Tổng kết hiện tại</p>
          {g.finalGradePublished ? (
            <p className="mt-1 text-5xl font-extrabold tracking-tight">
              {score(g.finalScore)}
              <span className="text-lg font-semibold text-white/70"> / 10</span>
            </p>
          ) : (
            <p className="mt-2 inline-flex items-center gap-1.5 rounded-full bg-white/15 px-3 py-1 text-sm font-semibold">
              <Lock className="size-4" strokeWidth={2} /> Chưa công bố điểm tổng
            </p>
          )}
        </div>
        <div className="flex shrink-0 flex-col items-center rounded-2xl bg-white/12 p-3 text-center">
          <RadialProgress inverted value={total ? (published / total) * 100 : 0} size={84} stroke={8} label={`${published}/${total}`} />
          <p className="mt-1 text-xs text-white/75">Cột đã công bố</p>
        </div>
      </div>
    </div>
  )
}

// Component names/weights are always visible; scores only for components the teacher published
export default function StudentGradesPage() {
  const grades = useStudentGrades()
  const [filter, setFilter] = useState('')
  const classes = usePortalClasses()
  const noClass = useStudentClasses().data?.length === 0
  return (
    <>
      <PageHeader
        icon={GraduationCap}
        eyebrow="Cổng học viên"
        title="Bảng điểm chi tiết"
        description="Thang điểm 10. Điểm chỉ hiện khi thầy cô công bố từng đầu điểm."
        actions={<PortalFilter value={filter} onChange={setFilter} />}
      />
      <QueryState query={grades}>
        {(all) => {
          const list = all.filter((g) => matchPortalFilter(g, filter, classes))
          return list.length === 0 ? (
            all.length === 0 && noClass ? (
              <NoClassState framed />
            ) : (
              <Card>
                <EmptyState icon={GraduationCap} title="Chưa có bảng điểm" description="Thầy cô chưa công bố đầu điểm nào." />
              </Card>
            )
          ) : (
            <div className="grid grid-cols-1 gap-8 xl:grid-cols-2">
              {list.map((g) => (
                <Reveal key={g.classId} variant="app" className="flex flex-col gap-4">
                  <ClassSummary g={g} />
                  <div className="flex flex-wrap gap-2">
                    {g.components.map((c) => (
                      <span key={c.componentName} className="rounded-full bg-primary-soft px-3 py-1 text-xs font-bold text-primary">
                        {c.componentName} {score(c.weightPercent)}%
                      </span>
                    ))}
                  </div>
                  <ul className="flex flex-col gap-3">
                    {g.components.map((c) => (
                      <li key={c.componentName} className="surface rounded-3xl p-4 md:p-5">
                        <div className="flex items-center gap-3">
                          <span
                            className={`inline-flex size-11 shrink-0 items-center justify-center rounded-2xl ${
                              c.published ? 'bg-primary-soft text-primary' : 'bg-accent-soft text-accent-strong'
                            }`}
                          >
                            {c.published ? (
                              <ClipboardList className="size-5" strokeWidth={1.75} />
                            ) : (
                              <Hourglass className="size-5" strokeWidth={1.75} />
                            )}
                          </span>
                          <div className="min-w-0 flex-1">
                            <p className="truncate font-bold text-ink">{c.componentName}</p>
                            <p className="text-xs text-ink-muted">
                              Trọng số {score(c.weightPercent)}%{c.published && ` · ${c.items.length} điểm nhỏ`}
                            </p>
                          </div>
                          {c.published ? (
                            <div className="text-right">
                              <p className="text-2xl font-extrabold text-primary">{score(c.average)}</p>
                              <span className="rounded-full bg-[#ecfdf5] px-2 py-0.5 text-[11px] font-bold text-success">Đã công bố</span>
                            </div>
                          ) : (
                            <span className="inline-flex items-center gap-1 rounded-full bg-[#f1f5f9] px-3 py-1 text-xs font-bold text-ink-muted">
                              <Lock className="size-3.5" strokeWidth={2} /> Chưa công bố
                            </span>
                          )}
                        </div>
                        {c.published && c.items.length > 1 && (
                          <div className="mt-3 flex flex-wrap gap-2 rounded-2xl bg-[#f1f5f9] p-2.5">
                            {c.items.map((i) => (
                              <span key={i.itemName} className="rounded-xl bg-paper px-2.5 py-1 text-xs text-ink-muted">
                                {i.itemName}: <span className="font-bold text-primary">{score(i.score)}</span>
                              </span>
                            ))}
                          </div>
                        )}
                        {c.published && c.items.some((i) => i.note) && (
                          <ul className="mt-2 flex flex-col gap-1.5">
                            {c.items
                              .filter((i) => i.note)
                              .map((i) => (
                                <li key={i.itemName} className="flex gap-2 rounded-xl bg-paper px-3 py-2 text-xs text-ink">
                                  <MessageSquareText className="mt-0.5 size-3.5 shrink-0 text-primary" strokeWidth={2} aria-hidden="true" />
                                  <span>
                                    <span className="font-semibold">{i.itemName}:</span> {i.note}
                                  </span>
                                </li>
                              ))}
                          </ul>
                        )}
                      </li>
                    ))}
                  </ul>
                  {g.finalGradePublished && (
                    <p className="flex items-center gap-2 rounded-2xl bg-accent-soft px-4 py-3 text-sm font-semibold text-accent-strong">
                      <Trophy className="size-4" strokeWidth={2} /> Điểm tổng đã được thầy cô công bố.
                    </p>
                  )}
                </Reveal>
              ))}
            </div>
          )
        }}
      </QueryState>
    </>
  )
}
