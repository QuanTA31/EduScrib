import { useCallback, useState } from 'react'
import { useForm } from 'react-hook-form'
import { useParams } from 'react-router'
import { toast } from 'sonner'
import { ArrowRight, CalendarX, CircleCheck, IdCard, KeyRound, ListOrdered, Save, Timer, UserRound } from 'lucide-react'
import Logo from '../../components/ui/Logo.jsx'
import Button from '../../components/ui/Button.jsx'
import { Field, Input } from '../../components/ui/Field.jsx'
import { ErrorState, SkeletonRows } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import TestRunner from '../../features/test-taking/TestRunner.jsx'
import ResultView from '../../features/test-taking/ResultView.jsx'
import { attemptStore, useAttemptResult, useStartByLink, useTestEntry } from '../../features/test-taking/api.js'
import { errorMessage } from '../../lib/api.js'
import { dateTime } from '../../lib/format.js'

const RULES = [
  { icon: Timer, title: 'Tự động đếm ngược', text: 'Đồng hồ chạy ngay khi bấm "Bắt đầu". Hết giờ, bài được tự động nộp.' },
  {
    icon: Save,
    title: 'Lưu từng câu trả lời',
    text: 'Mỗi lựa chọn được lưu ngay. Lỡ thoát giữa chừng: mở lại link, nhập đúng họ tên và mã để làm tiếp.',
  },
  { icon: CircleCheck, title: 'Chấm tự động khi nộp', text: 'Mỗi câu chọn 1 đáp án đúng; điểm được chấm ngay khi nộp.' },
]

/** Warning when starting now leaves less time than the duration because the test closes sooner (server clock). */
function closingSoonWarning(entry, offset) {
  if (!entry.openNow || !entry.closesAt || !entry.durationMinutes) return null
  const left = Math.floor((new Date(entry.closesAt).getTime() - (Date.now() + offset)) / 60000)
  if (left >= entry.durationMinutes) return null
  const when = left < 1 ? 'chưa đến 1 phút' : `khoảng ${left} phút`
  return `Bài đóng lúc ${dateTime(entry.closesAt).slice(11)} — nếu bắt đầu bây giờ bạn chỉ còn ${when} (ít hơn thời gian làm bài ${entry.durationMinutes} phút).`
}

function Entry({ linkToken, entry, onStarted }) {
  // Clock offset between server and this device, measured once when the entry loads
  const [offset] = useState(() => new Date(entry.serverNow).getTime() - Date.now())
  const warning = closingSoonWarning(entry, offset)
  const start = useStartByLink(linkToken)
  const { register, handleSubmit, formState } = useForm({ defaultValues: { passcode: '', takerName: '' } })
  const tiles = [
    {
      icon: Timer,
      label: 'Thời gian',
      value: entry.durationMinutes ? `${entry.durationMinutes} phút` : 'Không giới hạn',
      note: 'Đếm ngược tự động',
    },
    { icon: ListOrdered, label: 'Số câu', value: `${entry.questionCount} câu`, note: 'Trắc nghiệm 1 đáp án' },
    {
      icon: CalendarX,
      label: 'Hạn nộp',
      value: entry.closesAt ? dateTime(entry.closesAt).slice(11) : 'Không hạn',
      note: entry.closesAt ? `Ngày ${dateTime(entry.closesAt).slice(0, 10)}` : 'Làm bất kỳ lúc nào',
      danger: !!entry.closesAt,
    },
  ]
  return (
    <div className="surface overflow-hidden rounded-[32px]">
      <div className="h-1.5 bg-gradient-to-r from-primary to-[#7c3aed]" aria-hidden="true" />
      <div className="p-5 md:p-10">
        <div className="flex flex-wrap gap-2">
          <span className="rounded-full bg-primary-soft px-3 py-1 text-xs font-bold text-primary uppercase">Phòng thi trực tuyến</span>
          <span className="rounded-full bg-accent-soft px-3 py-1 text-xs font-bold text-accent-strong">Không cần tài khoản</span>
        </div>
        <h1 className="mt-4 text-[1.75rem] leading-tight font-extrabold tracking-tight text-ink md:text-[2.5rem]">{entry.title}</h1>
        <p className="mt-2 flex items-center gap-2 text-sm text-ink-muted md:text-base">
          <UserRound className="size-4 text-primary" strokeWidth={2} /> Giáo viên: <strong className="text-ink">{entry.teacherName}</strong>
        </p>
        {entry.description && <p className="mt-3 text-sm whitespace-pre-line text-ink-muted">{entry.description}</p>}

        <div className="mt-6 grid grid-cols-1 gap-3 rounded-3xl bg-[#f1f5f9] p-3 sm:grid-cols-3">
          {tiles.map((t) => (
            <div key={t.label} className="rounded-2xl bg-paper p-4">
              <div className="flex items-center justify-between">
                <p className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">{t.label}</p>
                <t.icon className="size-5 text-primary" strokeWidth={1.75} />
              </div>
              <p className={`mt-1 text-2xl font-extrabold ${t.danger ? 'text-danger' : 'text-ink'}`}>{t.value}</p>
              <p className={`text-xs font-semibold ${t.danger ? 'text-danger' : 'text-primary'}`}>{t.note}</p>
            </div>
          ))}
        </div>

        <div className="mt-8 grid grid-cols-1 gap-8 lg:grid-cols-2">
          <div>
            <p className="flex items-center gap-3 text-lg font-bold text-ink">
              <span className="inline-flex size-8 items-center justify-center rounded-lg bg-primary text-sm text-white">1</span>
              Thông tin thí sinh
            </p>
            {!entry.openNow ? (
              <p className="mt-5 rounded-2xl bg-accent-soft p-4 text-sm font-semibold text-accent-strong">
                {entry.opensAt && new Date(entry.opensAt) > new Date()
                  ? `Bài mở lúc ${dateTime(entry.opensAt)}.`
                  : 'Bài kiểm tra hiện không mở.'}
              </p>
            ) : entry.requiresLogin ? (
              <p className="mt-5 rounded-2xl bg-[#f1f5f9] p-4 text-sm">
                Bài này dành cho học viên đăng nhập. Hãy đăng nhập và vào mục Bài kiểm tra.
              </p>
            ) : (
              <form
                className="mt-5 flex flex-col gap-5"
                noValidate
                onSubmit={handleSubmit((v) =>
                  start.mutate(
                    { passcode: v.passcode.trim(), takerName: v.takerName.trim() },
                    {
                      onSuccess: (session) => {
                        if (session.resumed) toast.info('Tiếp tục bài làm dở — các câu đã chọn vẫn được giữ')
                        onStarted(session.attemptToken)
                      },
                      onError: (e) => toast.error(errorMessage(e)),
                    },
                  ),
                )}
              >
                {warning && <p className="rounded-2xl bg-accent-soft p-4 text-sm font-semibold text-accent-strong">{warning}</p>}
                <Field
                  label="Họ và tên"
                  required
                  hint="Giáo viên nhận ra bài của bạn qua tên này. Lỡ thoát giữa chừng? Nhập đúng họ tên này để làm tiếp."
                  error={formState.errors.takerName && 'Nhập họ tên'}
                >
                  {(id) => (
                    <Input
                      id={id}
                      icon={IdCard}
                      autoComplete="name"
                      placeholder="Ví dụ: Nguyễn Minh Anh"
                      {...register('takerName', { required: true, maxLength: 100 })}
                    />
                  )}
                </Field>
                <Field
                  label="Mã làm bài"
                  required
                  hint="Mã do giáo viên gửi cùng đường link"
                  error={formState.errors.passcode && 'Nhập mã giáo viên gửi'}
                >
                  {(id) => (
                    <Input
                      id={id}
                      icon={KeyRound}
                      autoComplete="off"
                      autoCapitalize="characters"
                      placeholder="Nhập mã làm bài"
                      {...register('passcode', { required: true })}
                    />
                  )}
                </Field>
                <Button type="submit" size="lg" className="w-full" disabled={start.isPending}>
                  Bắt đầu làm bài <ArrowRight className="size-5" strokeWidth={2} />
                </Button>
              </form>
            )}
          </div>
          <div>
            <p className="flex items-center gap-3 text-lg font-bold text-ink">
              <span className="inline-flex size-8 items-center justify-center rounded-lg bg-[#7c3aed] text-sm text-white">2</span>
              Quy chế làm bài
            </p>
            <ul className="mt-5 flex flex-col gap-3 rounded-3xl bg-[#f1f5f9] p-3">
              {RULES.map((r) => (
                <li key={r.title} className="flex gap-3 rounded-2xl bg-paper p-4">
                  <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-full bg-primary-soft text-primary">
                    <r.icon className="size-5" strokeWidth={1.75} />
                  </span>
                  <span>
                    <span className="block font-bold text-ink">{r.title}</span>
                    <span className="mt-0.5 block text-sm leading-relaxed text-ink-muted">{r.text}</span>
                  </span>
                </li>
              ))}
            </ul>
          </div>
        </div>
      </div>
    </div>
  )
}

function Finished({ attemptToken, onRestart }) {
  const result = useAttemptResult(attemptToken, true)
  if (result.isPending) return <SkeletonRows />
  if (result.isError) return <ErrorState error={result.error} onRetry={result.refetch} />
  return (
    <div className="flex flex-col gap-4">
      <ResultView result={result.data} />
      <Button variant="ghost" size="sm" className="self-center" onClick={onRestart}>
        Làm bài khác / làm lại
      </Button>
    </div>
  )
}

/** Public test page: link + passcode + typed name, no account (decided with the user). */
export default function TakeTestPage() {
  const { token } = useParams()
  const entry = useTestEntry(token)
  const [attemptToken, setAttemptToken] = useState(() => attemptStore.get(token))
  const [finished, setFinished] = useState(false)

  const started = (value) => {
    attemptStore.set(token, value)
    setAttemptToken(value)
    setFinished(false)
  }
  const onFinished = useCallback(() => setFinished(true), [])
  const onSessionLost = useCallback(() => {
    attemptStore.clear(token)
    setAttemptToken(null)
    toast.error('Bài làm đã được mở ở nơi khác. Mở lại link, nhập đúng họ tên và mã để làm tiếp.')
  }, [token])

  return (
    <div className="min-h-dvh bg-app">
      <header className="border-b border-line bg-paper">
        <div className={`mx-auto flex h-16 items-center px-4 ${attemptToken ? 'max-w-3xl' : 'max-w-6xl'}`}>
          <Logo subtitle="Phòng thi trực tuyến" />
        </div>
      </header>
      <main className={`mx-auto px-4 py-6 md:py-10 ${attemptToken ? 'max-w-3xl' : 'max-w-6xl'}`}>
        {entry.isPending ? (
          <SkeletonRows />
        ) : entry.isError ? (
          <ErrorState error={entry.error} />
        ) : attemptToken && finished ? (
          <Finished
            attemptToken={attemptToken}
            onRestart={() => {
              attemptStore.clear(token)
              setAttemptToken(null)
              setFinished(false)
            }}
          />
        ) : attemptToken ? (
          <TestRunner attemptToken={attemptToken} onFinished={onFinished} onSessionLost={onSessionLost} />
        ) : (
          <Reveal variant="app">
            <Entry linkToken={token} entry={entry.data} onStarted={started} />
          </Reveal>
        )}
      </main>
    </div>
  )
}
