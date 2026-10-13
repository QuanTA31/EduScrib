import { AlertTriangle, ArrowRight, CalendarDays, ChevronRight, ClipboardCheck, GraduationCap, KeyRound, QrCode, Timer, Video, Wallet } from 'lucide-react'
import { Link } from 'react-router'
import Button from '../../components/ui/Button.jsx'
import RadialProgress from '../../components/ui/RadialProgress.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import { EmptyState, QueryState, Skeleton } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useStudentOverview } from '../../features/student/api.js'
import { day, DAY_LABELS, money, time } from '../../lib/format.js'

const isoDay = (d) => (d.day() === 0 ? 7 : d.day())

function whenLabel(startsAt) {
  const d = day(startsAt)
  const today = day(new Date()).format('YYYY-MM-DD')
  const tomorrow = day(new Date()).add(1, 'day').format('YYYY-MM-DD')
  const key = d.format('YYYY-MM-DD')
  if (key === today) return 'Hôm nay'
  if (key === tomorrow) return 'Ngày mai'
  return `${DAY_LABELS[isoDay(d)]} ${d.format('DD/MM')}`
}

// Indigo hero card for the next class with the online-room shortcut
function NextClassCard({ s }) {
  return (
    <div className="relative overflow-hidden rounded-[28px] bg-gradient-to-br from-primary via-[#5b4ef0] to-[#7c3aed] p-6 text-white shadow-glow md:p-7">
      <div className="pointer-events-none absolute -right-16 -bottom-16 size-56 rounded-full border-[18px] border-white/10" aria-hidden="true" />
      <div className="relative flex flex-wrap items-center justify-between gap-2">
        <span className="inline-flex items-center gap-1.5 rounded-full bg-white/15 px-3 py-1 text-sm font-semibold">
          <Timer className="size-4" strokeWidth={2} /> {whenLabel(s.startsAt)} · {time(s.startsAt)} – {time(s.endsAt)}
        </span>
        {s.meetingUrl && <span className="rounded-full bg-white/15 px-3 py-1 text-xs font-bold">Trực tuyến</span>}
      </div>
      <p className="relative mt-5 text-xs font-bold tracking-[0.08em] text-white/70 uppercase">Lớp học tiếp theo</p>
      <p className="relative mt-1 text-2xl leading-tight font-extrabold md:text-3xl">{s.className}</p>
      <p className="relative mt-1 text-sm text-white/75">{s.teacherName}</p>
      {s.overlapsOtherClass && (
        <p className="relative mt-2 inline-flex items-center gap-1.5 rounded-full bg-white/15 px-3 py-1 text-xs font-bold">
          <AlertTriangle className="size-3.5" strokeWidth={2} /> Trùng giờ với lớp khác
        </p>
      )}
      <div className="relative mt-6 flex flex-col gap-3 sm:flex-row">
        {s.meetingUrl && (
          <Button href={s.meetingUrl} target="_blank" rel="noreferrer" variant="light" size="lg">
            <Video className="size-5" strokeWidth={2} /> Vào phòng học
          </Button>
        )}
        <Button to="/learn/materials" variant="outline-dark" size="lg">
          Xem tài liệu
        </Button>
      </div>
    </div>
  )
}

export default function StudentOverviewPage() {
  const overview = useStudentOverview()
  return (
    <QueryState query={overview} skeleton={<Skeleton className="h-96 rounded-3xl" />}>
      {(o) => {
        const attendance = o.totalMarkedSessions ? Math.round((o.attendedSessions / o.totalMarkedSessions) * 100) : null
        const [next, ...rest] = o.upcomingSessions
        return (
          <>
            <div className="mb-6">
              <h1 className="text-[1.75rem] leading-tight font-extrabold tracking-tight text-ink md:text-[2rem]">Chào {o.displayName} 👋</h1>
              <p className="mt-1 text-sm text-ink-muted md:text-base">
                Lịch học, điểm và học phí của bạn ở một nơi. Phụ huynh có thể xem cùng tài khoản này.
              </p>
            </div>
            {o.classCount === 0 ? (
              <Card>
                <EmptyState
                  icon={KeyRound}
                  title="Bạn chưa ở lớp nào"
                  description="Nhập mã lớp thầy cô gửi để xin vào lớp, hoặc nhập mã nhận hồ sơ nếu thầy cô đã tạo hồ sơ cho bạn."
                  action={
                    <Button size="sm" to="/learn/join">
                      Vào lớp bằng mã
                    </Button>
                  }
                />
              </Card>
            ) : (
              <div className="grid grid-cols-1 gap-6 xl:grid-cols-3">
                <div className="flex flex-col gap-6 xl:col-span-2">
                  {next ? (
                    <Reveal variant="app">
                      <NextClassCard s={next} />
                    </Reveal>
                  ) : (
                    <Card>
                      <EmptyState icon={CalendarDays} title="Không có buổi học trong 7 ngày tới" />
                    </Card>
                  )}

                  {o.unpaidAmount > 0 && (
                    <Reveal variant="app" className="surface rounded-3xl p-5 md:p-6">
                      <div className="flex gap-4">
                        <span className="inline-flex size-12 shrink-0 items-center justify-center rounded-2xl bg-accent-soft text-accent-strong">
                          <Wallet className="size-6" strokeWidth={1.75} />
                        </span>
                        <div className="min-w-0 flex-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <p className="text-xs font-bold tracking-[0.06em] text-accent-strong uppercase">Thông báo học phí</p>
                            {o.overdueInvoiceCount > 0 && (
                              <span className="rounded-full bg-[#fef2f2] px-2.5 py-0.5 text-xs font-bold text-danger">
                                {o.overdueInvoiceCount} phiếu quá hạn
                              </span>
                            )}
                          </div>
                          <p className="mt-1 text-[1.75rem] font-extrabold tracking-tight text-ink">{money(o.unpaidAmount)}</p>
                          <p className="text-sm text-ink-muted">{o.unpaidInvoiceCount} phiếu học phí chưa đóng</p>
                        </div>
                      </div>
                      <Button to="/learn/tuition" size="lg" className="mt-5 w-full">
                        <QrCode className="size-5" strokeWidth={2} /> Mở mã VietQR chuyển khoản
                      </Button>
                    </Reveal>
                  )}

                  <Reveal variant="app">
                    <Card>
                      <CardHeader
                        icon={CalendarDays}
                        title="Buổi học 7 ngày tới"
                        actions={
                          <Button variant="soft" size="sm" to="/learn/schedule">
                            Xem lịch <ArrowRight className="size-4" strokeWidth={2} />
                          </Button>
                        }
                      />
                      <CardBody>
                        {rest.length === 0 ? (
                          <p className="py-4 text-center text-sm text-ink-muted">Không còn buổi học nào khác trong 7 ngày tới.</p>
                        ) : (
                          <ul className="flex flex-col gap-2.5">
                            {rest.map((s) => (
                              <li key={s.id} className="flex items-center gap-4 rounded-2xl bg-[#f1f5f9] p-3.5">
                                <div className="w-14 shrink-0 rounded-xl bg-paper py-1.5 text-center">
                                  <p className="text-[11px] font-bold text-primary uppercase">{day(s.startsAt).format('ddd')}</p>
                                  <p className="font-extrabold text-ink">{day(s.startsAt).format('DD/MM')}</p>
                                </div>
                                <div className="min-w-0 flex-1">
                                  <p className="line-clamp-2 font-bold break-words text-ink">{s.className}</p>
                                  <p className="truncate text-xs text-ink-muted">
                                    {time(s.startsAt)} – {time(s.endsAt)} · {s.teacherName}
                                  </p>
                                  {s.overlapsOtherClass && <p className="text-xs font-bold text-danger">Trùng giờ với lớp khác</p>}
                                </div>
                                {s.meetingUrl && (
                                  <Button variant="ghost" size="icon" href={s.meetingUrl} target="_blank" rel="noreferrer" aria-label="Vào phòng học online">
                                    <Video className="size-5" strokeWidth={1.75} />
                                  </Button>
                                )}
                              </li>
                            ))}
                          </ul>
                        )}
                      </CardBody>
                    </Card>
                  </Reveal>
                </div>

                <div className="flex flex-col gap-6">
                  <Reveal variant="app">
                    <Card>
                      <CardHeader
                        title="Kết quả học tập"
                        actions={
                          <Link to="/learn/grades" className="inline-flex min-h-11 items-center gap-1 text-sm font-bold text-primary md:min-h-0">
                            Sổ điểm <ChevronRight className="size-4" strokeWidth={2} />
                          </Link>
                        }
                      />
                      <CardBody className="flex flex-col items-center gap-4">
                        <RadialProgress
                          value={attendance ?? 0}
                          label={attendance == null ? '—' : `${attendance}%`}
                          caption="Chuyên cần"
                          size={150}
                        />
                        <p className="text-sm text-ink-muted">
                          {o.attendedSessions}/{o.totalMarkedSessions} buổi có mặt
                        </p>
                        <div className="grid w-full grid-cols-2 gap-2.5">
                          <Link to="/learn/grades" className="rounded-2xl bg-[#f1f5f9] p-3 hover:bg-primary-soft">
                            <GraduationCap className="size-5 text-primary" strokeWidth={1.75} />
                            <p className="mt-1 text-sm font-bold text-ink">Bảng điểm</p>
                            <p className="text-xs text-ink-muted">{o.classCount} lớp đang học</p>
                          </Link>
                          <Link to="/learn/tests" className="rounded-2xl bg-[#f1f5f9] p-3 hover:bg-primary-soft">
                            <ClipboardCheck className="size-5 text-primary" strokeWidth={1.75} />
                            <p className="mt-1 text-sm font-bold text-ink">Bài kiểm tra</p>
                            <p className="text-xs text-ink-muted">Làm bài & xem kết quả</p>
                          </Link>
                        </div>
                      </CardBody>
                    </Card>
                  </Reveal>
                </div>
              </div>
            )}
          </>
        )
      }}
    </QueryState>
  )
}
