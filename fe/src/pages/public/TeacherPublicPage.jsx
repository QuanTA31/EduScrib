import { useState } from 'react'
import { useParams } from 'react-router'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { ArrowRight, Award, BadgeCheck, Briefcase, CalendarClock, CheckCircle2, Globe, GraduationCap, Quote, Send, ShieldCheck, UserRoundX, Users } from 'lucide-react'
import MarketingHeader from '../../components/layout/MarketingHeader.jsx'
import Footer from '../../components/layout/Footer.jsx'
import Container from '../../components/ui/Container.jsx'
import Eyebrow from '../../components/ui/Eyebrow.jsx'
import Button from '../../components/ui/Button.jsx'
import { Field, Input, Select, Textarea } from '../../components/ui/Field.jsx'
import { ErrorState, Skeleton } from '../../components/ui/Feedback.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import { usePublicTeacher, useSubmitLead } from '../../features/common/api.js'
import { errorMessage } from '../../lib/api.js'
import { date, feeLabel, initials, slotsLabel } from '../../lib/format.js'
import { THEME_COLOR } from '../../lib/labels.js'

const EXPERIENCE_TILES = ['bg-primary-soft text-primary', 'bg-[#f3e8ff] text-[#7c3aed]', 'bg-accent-soft text-accent-strong', 'bg-[#e0f2fe] text-info']
const CLASS_TAGS = ['bg-primary-soft text-primary', 'bg-[#f3e8ff] text-[#7c3aed]', 'bg-accent-soft text-accent-strong']

const normalizePhone = (v) => (v ?? '').replace(/[\s.\-()]/g, '')
const PHONE_PATTERN = /^\+?\d{8,15}$/
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const NEED_CONTACT = 'Nhập số điện thoại hoặc email để giáo viên liên hệ'

function LeadForm({ slug, classes, form }) {
  const submit = useSubmitLead(slug)
  const [sent, setSent] = useState(false)
  const { register, handleSubmit, formState, setError, trigger } = form
  const { errors } = formState
  const onSubmit = (v) =>
    submit.mutate(
      {
        ...v,
        classId: v.classId ? Number(v.classId) : null,
        phoneNumber: normalizePhone(v.phoneNumber) || null,
        email: v.email.trim() || null,
      },
      {
        onSuccess: () => setSent(true),
        onError: (e) => {
          const data = e.response?.data
          const fields = Object.entries(data?.fieldErrors ?? {})
          if (fields.length > 0) {
            fields.forEach(([field, message], i) => setError(field, { message }, { shouldFocus: i === 0 }))
          } else if (e.response?.status === 400 && /điện thoại|email/i.test(data?.detail ?? '')) {
            setError('phoneNumber', { message: data.detail }, { shouldFocus: true })
          } else {
            toast.error(errorMessage(e))
          }
        },
      },
    )
  if (sent) {
    return (
      <div className="flex flex-col items-center gap-3 py-10 text-center">
        <span className="inline-flex size-16 items-center justify-center rounded-full bg-success/10 text-success">
          <CheckCircle2 className="size-8" strokeWidth={1.6} />
        </span>
        <p className="text-xl font-bold">Đã gửi đăng ký!</p>
        <p className="text-sm text-ink-muted">Giáo viên sẽ liên hệ lại với bạn sớm.</p>
      </div>
    )
  }
  return (
    <form onSubmit={handleSubmit(onSubmit)} className="grid grid-cols-1 gap-4 sm:grid-cols-2" noValidate>
      <Field label="Họ tên phụ huynh / người liên hệ" required error={formState.errors.contactName && 'Vui lòng nhập họ tên'} className="sm:col-span-2">
        {(id) => <Input id={id} autoComplete="name" placeholder="Ví dụ: Nguyễn Thị Mai" {...register('contactName', { required: true })} />}
      </Field>
      <Field label="Số điện thoại" error={errors.phoneNumber?.message}>
        {(id) => (
          <Input
            id={id}
            type="tel"
            inputMode="tel"
            autoComplete="tel"
            placeholder="0912 345 678"
            {...register('phoneNumber', {
              validate: (v, all) => {
                const p = normalizePhone(v)
                if (!p && !all.email?.trim()) return NEED_CONTACT
                if (p && !PHONE_PATTERN.test(p)) return 'Số điện thoại chưa đúng (VD: 0912 345 678)'
                return true
              },
            })}
          />
        )}
      </Field>
      <Field label="Email" error={errors.email?.message}>
        {(id) => (
          <Input
            id={id}
            type="email"
            autoComplete="email"
            placeholder="ten@email.com"
            {...register('email', {
              pattern: { value: EMAIL_PATTERN, message: 'Email chưa đúng (VD: ten@email.com)' },
              onChange: () => {
                if (errors.phoneNumber?.message === NEED_CONTACT) trigger('phoneNumber')
              },
            })}
          />
        )}
      </Field>
      <Field label="Tên học viên & lớp đang học">
        {(id) => <Input id={id} placeholder="VD: Bé Mai – lớp 6" {...register('studentName')} />}
      </Field>
      <Field label="Lớp quan tâm">
        {(id) => (
          <Select id={id} {...register('classId')}>
            <option value="">Chưa chọn</option>
            {classes.map((c) => (
              <option key={c.classId} value={c.classId}>
                {c.className}
              </option>
            ))}
          </Select>
        )}
      </Field>
      <Field label="Mục tiêu & lời nhắn" className="sm:col-span-2">
        {(id) => <Textarea id={id} placeholder="Ví dụ: con đang được 6,5 điểm, mục tiêu đạt 8+…" {...register('message')} />}
      </Field>
      <div className="sm:col-span-2">
        <Button type="submit" size="lg" disabled={submit.isPending} className="w-full">
          <Send className="size-5" strokeWidth={2} /> Gửi thông tin đăng ký
        </Button>
        <p className="mt-2 text-center text-xs text-ink-muted">Cần ít nhất số điện thoại hoặc email để giáo viên liên hệ.</p>
      </div>
    </form>
  )
}

function PageShell({ children }) {
  return (
    <>
      <MarketingHeader />
      {children}
      <Footer />
    </>
  )
}

export default function TeacherPublicPage() {
  const { slug } = useParams()
  const page = usePublicTeacher(slug)
  const form = useForm({
    defaultValues: { classId: '', contactName: '', phoneNumber: '', email: '', studentName: '', message: '' },
  })

  /** Preselects a class in the enquiry form and scrolls to it. */
  const pickClass = (id) => {
    form.setValue('classId', String(id))
    document.getElementById('dang-ky')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }

  if (page.isPending) {
    return (
      <PageShell>
        <Container className="py-24">
          <Skeleton className="h-96 rounded-3xl" />
        </Container>
      </PageShell>
    )
  }
  if (page.isError && page.error?.response?.status === 404) {
    return (
      <PageShell>
        <Container className="py-20 md:py-28">
          <Reveal className="mx-auto flex max-w-xl flex-col items-center text-center">
            <span className="inline-flex size-16 items-center justify-center rounded-full bg-primary-soft text-primary">
              <UserRoundX className="size-8" strokeWidth={1.6} />
            </span>
            <h1 className="mt-6 text-[1.75rem] font-extrabold tracking-tight sm:text-4xl">Không tìm thấy trang giáo viên</h1>
            <p className="mt-3 text-ink-muted">
              Đường dẫn có thể đã đổi hoặc giáo viên đang tạm ẩn trang. Hãy hỏi lại giáo viên đường dẫn mới.
            </p>
            <div className="mt-8 flex w-full flex-col gap-3 sm:w-auto sm:flex-row">
              <Button to="/" size="lg" className="w-full sm:w-auto">
                Về trang chủ EduScrib
              </Button>
              <Button to="/register" variant="secondary" size="lg" className="w-full sm:w-auto">
                Bạn là giáo viên? Đăng ký EduScrib
              </Button>
            </div>
          </Reveal>
        </Container>
      </PageShell>
    )
  }
  if (page.isError) {
    return (
      <PageShell>
        <Container className="py-24">
          <ErrorState error={page.error} onRetry={() => page.refetch()} />
        </Container>
      </PageShell>
    )
  }
  const t = page.data
  const theme = THEME_COLOR[t.themeColor] ?? THEME_COLOR.INDIGO
  const displayName = [t.honorific, t.fullName].filter(Boolean).join(' ')
  // Public images: plain URLs are fine here (no authentication)
  const imageUrl = (kind) => `/api/v1/public/teachers/${encodeURIComponent(t.slug)}/${kind}`
  const links = [
    t.facebookUrl && { href: t.facebookUrl, label: 'Facebook' },
    t.youtubeUrl && { href: t.youtubeUrl, label: 'YouTube' },
    t.websiteUrl && { href: t.websiteUrl, label: 'Website' },
  ].filter(Boolean)
  const anchors = [
    t.experiences.length > 0 && { href: '#kinh-nghiem', label: 'Kinh nghiệm' },
    { href: '#lop-hoc', label: 'Lớp tuyển sinh' },
    { href: '#dang-ky', label: 'Đăng ký học' },
  ].filter(Boolean)

  return (
    <PageShell>
      <div className="sticky top-16 z-30 border-b border-line bg-paper/90 backdrop-blur-md md:top-[72px]">
        <Container className="flex h-14 items-center justify-between gap-4">
          <p className="flex min-w-0 items-center gap-2 font-bold text-ink">
            <span className="truncate">{displayName}</span>
            <BadgeCheck className="size-5 shrink-0 text-primary" strokeWidth={2} aria-label="Giáo viên trên EduScrib" />
          </p>
          <nav aria-label="Mục trên trang" className="hidden items-center gap-6 md:flex">
            {anchors.map((a) => (
              <a key={a.href} href={a.href} className="text-sm font-medium text-ink-muted hover:text-primary">
                {a.label}
              </a>
            ))}
          </nav>
          <Button href="#dang-ky" size="sm" className="shrink-0">
            Đăng ký tư vấn
          </Button>
        </Container>
      </div>

      <main>
        <section className="relative bg-gradient-to-b from-lavender to-app">
          {t.hasCover && (
            <div className="absolute inset-x-0 top-0 h-48 overflow-hidden md:h-64" aria-hidden="true">
              <img src={imageUrl('cover')} alt="" className="size-full object-cover" />
              <div className="absolute inset-0 bg-gradient-to-b from-transparent to-lavender" />
            </div>
          )}
          <Container className="relative grid grid-cols-1 items-center gap-10 py-14 md:py-20 lg:grid-cols-[0.8fr_1.2fr] lg:gap-16">
            <Reveal className="relative mx-auto w-full max-w-sm lg:max-w-none">
              <div
                className={`relative flex aspect-[4/5] items-center justify-center overflow-hidden rounded-[32px] bg-gradient-to-br ${theme.hero} text-8xl font-extrabold text-white shadow-float`}
              >
                {t.hasAvatar ? (
                  <img src={imageUrl('avatar')} alt={`Ảnh ${displayName}`} className="absolute inset-0 size-full object-cover" />
                ) : (
                  initials(t.fullName)
                )}
              </div>
              <div className="surface absolute -bottom-6 left-4 flex items-center gap-3 rounded-2xl px-4 py-3 shadow-float sm:left-6">
                <span className={`inline-flex size-10 items-center justify-center rounded-xl ${theme.soft} ${theme.text}`}>
                  <Award className="size-5" strokeWidth={1.75} />
                </span>
                <span className="leading-tight">
                  <span className="block text-sm font-bold text-ink">
                    {t.yearsOfExperience ? `${t.yearsOfExperience} năm kinh nghiệm` : `${t.openClasses.length} lớp đang tuyển sinh`}
                  </span>
                  <span className="text-xs text-ink-muted">
                    {t.yearsOfExperience ? `${t.openClasses.length} lớp đang tuyển sinh` : 'Giáo viên trên EduScrib'}
                  </span>
                </span>
              </div>
            </Reveal>
            <Reveal delay={0.1}>
              <span className={`inline-flex items-center gap-2 rounded-full px-3.5 py-1.5 text-xs font-bold ${theme.soft} ${theme.text}`}>
                <GraduationCap className="size-4" strokeWidth={2} /> {t.slogan || 'Gia sư & giáo viên tự do'}
              </span>
              <h1 className="mt-4 text-[2.25rem] leading-tight font-extrabold tracking-tight sm:text-5xl lg:text-6xl">{displayName}</h1>
              {t.headline && (
                <blockquote className="surface mt-6 rounded-3xl border-l-4 border-l-primary p-5 md:p-6">
                  <Quote className="size-6 text-primary-light" strokeWidth={2} aria-hidden="true" />
                  <p className="mt-2 text-lg leading-relaxed text-ink italic md:text-xl">{t.headline}</p>
                </blockquote>
              )}
              {t.biography && <p className="mt-6 max-w-[65ch] text-base leading-relaxed whitespace-pre-line text-ink-muted md:text-lg">{t.biography}</p>}
              {links.length > 0 && (
                <ul className="mt-5 flex flex-wrap gap-2" aria-label="Liên kết của giáo viên">
                  {links.map((l) => (
                    <li key={l.label}>
                      <a
                        href={l.href}
                        target="_blank"
                        rel="noopener noreferrer nofollow"
                        className="inline-flex min-h-11 items-center gap-1.5 rounded-full border border-line bg-paper px-4 text-sm font-semibold text-ink transition-colors hover:border-primary/30 hover:bg-primary-soft/50 md:min-h-9"
                      >
                        <Globe className="size-4" strokeWidth={1.75} aria-hidden="true" /> {l.label}
                      </a>
                    </li>
                  ))}
                </ul>
              )}
              <div className="mt-8 flex flex-col gap-3 sm:flex-row">
                <Button href="#dang-ky" size="lg">
                  Đăng ký học <ArrowRight className="size-5" strokeWidth={2} />
                </Button>
                <Button href="#lop-hoc" variant="secondary" size="lg">
                  Xem lớp đang mở
                </Button>
              </div>
            </Reveal>
          </Container>
        </section>

        {t.experiences.length > 0 && (
          <section id="kinh-nghiem" className="scroll-mt-36 bg-app">
            <Container className="py-16 md:py-20">
              <Reveal>
                <Eyebrow>Bằng chứng học thuật</Eyebrow>
                <h2 className="mt-3 text-[1.75rem] font-extrabold tracking-tight sm:text-4xl">Bằng cấp & kinh nghiệm giảng dạy</h2>
              </Reveal>
              <RevealGroup className="mt-10 grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-4">
                {t.experiences.map((e, i) => (
                  <RevealItem key={`${e.title}-${e.startYear}`} className="surface flex flex-col rounded-3xl p-6">
                    <span className={`inline-flex size-12 items-center justify-center rounded-2xl ${EXPERIENCE_TILES[i % EXPERIENCE_TILES.length]}`}>
                      <Briefcase className="size-6" strokeWidth={1.6} />
                    </span>
                    {e.organization && <p className="mt-5 text-xs font-bold text-primary">{e.organization}</p>}
                    <h3 className="mt-1 text-lg leading-snug font-bold text-ink">{e.title}</h3>
                    {e.description && <p className="mt-2 text-sm leading-relaxed text-ink-muted">{e.description}</p>}
                    {(e.startYear || e.endYear) && (
                      <p className="mt-auto pt-5 text-xs font-bold text-ink-muted">
                        {e.startYear ?? ''}
                        {e.startYear ? ' – ' : ''}
                        {e.endYear ?? 'nay'}
                      </p>
                    )}
                  </RevealItem>
                ))}
              </RevealGroup>
            </Container>
          </section>
        )}

        <section id="lop-hoc" className="scroll-mt-36 bg-paper">
          <Container className="py-16 md:py-20">
            <Reveal className="flex flex-col gap-3 md:flex-row md:items-end md:justify-between">
              <div>
                <span className="inline-flex rounded-full bg-accent-soft px-3 py-1 text-xs font-bold text-accent-strong">Đang tuyển sinh</span>
                <h2 className="mt-3 text-[1.75rem] font-extrabold tracking-tight sm:text-4xl">Các lớp học đang mở ghi danh</h2>
              </div>
              <p className="max-w-md text-ink-muted">Sĩ số giới hạn để giáo viên theo sát tiến độ từng học viên qua từng buổi.</p>
            </Reveal>
            {t.openClasses.length === 0 ? (
              <p className="surface mt-8 rounded-3xl p-6 text-ink-muted">Hiện chưa có lớp tuyển sinh. Bạn vẫn có thể để lại thông tin bên dưới.</p>
            ) : (
              <RevealGroup className="mt-10 grid grid-cols-1 gap-5 md:grid-cols-2 lg:grid-cols-3">
                {t.openClasses.map((c, i) => {
                  const slots = c.weeklyScheduleJson ? JSON.parse(c.weeklyScheduleJson) : []
                  const tag = [c.subjectName, c.gradeLevel].filter(Boolean).join(' · ')
                  return (
                    <RevealItem key={c.classId} className="relative">
                      {c.seatsRemaining != null && c.seatsRemaining <= 5 && (
                        <span className="absolute -top-3 right-6 z-10 rounded-full bg-primary px-3 py-1 text-xs font-bold text-white">
                          Chỉ còn {c.seatsRemaining} chỗ
                        </span>
                      )}
                      <article className="surface flex h-full flex-col rounded-3xl p-6 md:p-7">
                        {tag && <span className={`w-fit rounded-full px-2.5 py-0.5 text-xs font-bold ${CLASS_TAGS[i % CLASS_TAGS.length]}`}>{tag}</span>}
                        <h3 className="mt-3 text-xl leading-snug font-extrabold tracking-tight md:text-2xl">{c.className}</h3>
                        {c.publicDescription && <p className="mt-2 text-sm leading-relaxed text-ink-muted">{c.publicDescription}</p>}
                        <ul className="mt-5 flex flex-col gap-2.5 rounded-2xl bg-[#f1f5f9] p-4 text-sm text-ink">
                          <li className="flex gap-2.5">
                            <CalendarClock className="mt-0.5 size-4 shrink-0 text-primary" strokeWidth={1.75} />
                            {slotsLabel(slots) || 'Liên hệ'} · từ {date(c.startDate)}
                          </li>
                          {c.seatsRemaining != null && (
                            <li className="flex gap-2.5">
                              <Users className="mt-0.5 size-4 shrink-0 text-primary" strokeWidth={1.75} /> Còn {c.seatsRemaining} chỗ
                            </li>
                          )}
                        </ul>
                        <div className="mt-auto pt-6">
                          {c.feeModel && (
                            <p className="mb-4 flex items-baseline justify-between gap-2">
                              <span className="text-sm text-ink-muted">Học phí</span>
                              <span className="text-2xl font-extrabold text-primary">{feeLabel(c.feeModel, c.feeAmount)}</span>
                            </p>
                          )}
                          <Button className="w-full" onClick={() => pickClass(c.classId)}>
                            Đăng ký tư vấn lớp này <ArrowRight className="size-4" strokeWidth={2} />
                          </Button>
                        </div>
                      </article>
                    </RevealItem>
                  )
                })}
              </RevealGroup>
            )}
          </Container>
        </section>

        <section id="dang-ky" className="scroll-mt-36 bg-app">
          <Container className="py-16 md:py-24">
            <Reveal className="surface mx-auto grid max-w-5xl grid-cols-1 gap-10 rounded-[32px] p-6 md:p-10 lg:grid-cols-[0.9fr_1.1fr]">
              <div>
                <span className="inline-flex rounded-full bg-primary-soft px-3 py-1 text-xs font-bold text-primary">Đăng ký tư vấn · Miễn phí</span>
                <h2 className="mt-4 text-[1.75rem] leading-tight font-extrabold tracking-tight sm:text-4xl">
                  Để lại thông tin, giáo viên sẽ liên hệ
                </h2>
                <ul className="mt-6 flex flex-col gap-3 text-sm text-ink">
                  {['Tư vấn lớp phù hợp với trình độ hiện tại', 'Thông tin lịch học, học phí và sĩ số', 'Giáo viên gọi lại hoặc gửi email trực tiếp'].map(
                    (text) => (
                      <li key={text} className="flex gap-2.5">
                        <CheckCircle2 className="mt-0.5 size-4 shrink-0 text-primary" strokeWidth={2} /> {text}
                      </li>
                    ),
                  )}
                </ul>
                <p className="mt-6 flex gap-2.5 rounded-2xl bg-[#f1f5f9] p-4 text-xs leading-relaxed text-ink-muted">
                  <ShieldCheck className="size-4 shrink-0 text-primary" strokeWidth={2} />
                  Thông tin chỉ gửi tới giáo viên này để liên hệ tư vấn.
                </p>
              </div>
              <LeadForm slug={slug} classes={t.openClasses} form={form} />
            </Reveal>
          </Container>
        </section>
      </main>
    </PageShell>
  )
}
