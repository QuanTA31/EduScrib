import { useMemo } from 'react'
import { useForm, useWatch } from 'react-hook-form'
import { toast } from 'sonner'
import { ExternalLink, UserRound } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Checkbox, Field, Input, Textarea } from '../../../components/ui/Field.jsx'
import { QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import { useTeacherProfile, useUpdateTeacherProfile } from '../../../features/teacher/api.js'
import { errorMessage } from '../../../lib/api.js'
import { ExperiencesCard, ProfileImagesCard } from '../../../features/teacher/components/ProfileExtrasCards.jsx'
import { THEME_COLOR } from '../../../lib/labels.js'

/** Public profile form (name, slug, bio, links, theme colour). */
function ProfileCard({ profile }) {
  const update = useUpdateTeacherProfile()
  const values = useMemo(
    () => ({
      ...profile,
      phoneNumber: profile.phoneNumber ?? '',
      headline: profile.headline ?? '',
      biography: profile.biography ?? '',
      honorific: profile.honorific ?? '',
      slogan: profile.slogan ?? '',
      yearsOfExperience: profile.yearsOfExperience ?? '',
      facebookUrl: profile.facebookUrl ?? '',
      youtubeUrl: profile.youtubeUrl ?? '',
      websiteUrl: profile.websiteUrl ?? '',
      themeColor: profile.themeColor ?? 'INDIGO',
    }),
    [profile],
  )
  const { register, control, handleSubmit, formState, setValue } = useForm({ values })
  const theme = useWatch({ control, name: 'themeColor' })
  const url = { pattern: { value: /^$|^https?:\/\/.+/, message: 'Liên kết phải bắt đầu bằng http:// hoặc https://' } }
  const onSubmit = (v) =>
    update.mutate(
      {
        fullName: v.fullName,
        phoneNumber: v.phoneNumber || null,
        publicSlug: v.publicSlug,
        headline: v.headline || null,
        biography: v.biography || null,
        profilePublic: v.profilePublic,
        // Empty strings clear the portfolio extras; 0 clears the years of experience
        honorific: v.honorific.trim(),
        slogan: v.slogan.trim(),
        yearsOfExperience: v.yearsOfExperience === '' ? 0 : Number(v.yearsOfExperience),
        facebookUrl: v.facebookUrl.trim(),
        youtubeUrl: v.youtubeUrl.trim(),
        websiteUrl: v.websiteUrl.trim(),
        themeColor: v.themeColor,
      },
      { onSuccess: () => toast.success('Đã lưu hồ sơ'), onError: (e) => toast.error(errorMessage(e)) },
    )
  return (
    <Card>
      <CardHeader
        icon={UserRound}
        title="Hồ sơ & trang giới thiệu"
        subtitle="Thông tin hiển thị với học viên, phụ huynh và trên trang giới thiệu công khai"
        actions={
          <Button variant="ghost" size="xs" to={`/t/${profile.publicSlug}`} target="_blank">
            <ExternalLink className="size-3.5" strokeWidth={1.5} /> Xem trang
          </Button>
        }
      />
      <CardBody>
        <form onSubmit={handleSubmit(onSubmit)} className="grid grid-cols-1 gap-4 md:grid-cols-2" noValidate>
          <Field label="Họ và tên" required error={formState.errors.fullName && 'Nhập họ tên'}>
            {(id) => <Input id={id} {...register('fullName', { required: true })} />}
          </Field>
          <Field label="Email đăng nhập">{(id) => <Input id={id} value={profile.email ?? ''} disabled readOnly />}</Field>
          <Field label="Số điện thoại">{(id) => <Input id={id} type="tel" {...register('phoneNumber')} />}</Field>
          <Field label="Đường dẫn trang giới thiệu" hint={`eduscrib.vn/t/${profile.publicSlug}`}>
            {(id) => <Input id={id} {...register('publicSlug', { required: true })} />}
          </Field>
          <Field label="Danh xưng" hint="VD: Cô, Thầy, ThS. — hiện trước tên trên trang công khai">
            {(id) => <Input id={id} maxLength={30} {...register('honorific')} />}
          </Field>
          <Field label="Số năm kinh nghiệm">
            {(id) => <Input id={id} type="number" min="0" max="80" inputMode="numeric" {...register('yearsOfExperience')} />}
          </Field>
          <Field label="Slogan" hint="Hiện trên trang công khai và phiếu báo cáo tháng" className="md:col-span-2">
            {(id) => <Input id={id} maxLength={200} placeholder="VD: Học chắc nền tảng – tự tin bứt phá" {...register('slogan')} />}
          </Field>
          <Field label="Giới thiệu ngắn" className="md:col-span-2">
            {(id) => <Input id={id} {...register('headline')} />}
          </Field>
          <Field label="Giới thiệu chi tiết" className="md:col-span-2">
            {(id) => <Textarea id={id} rows={4} {...register('biography')} />}
          </Field>
          <Field label="Facebook" error={formState.errors.facebookUrl?.message}>
            {(id) => <Input id={id} type="url" placeholder="https://facebook.com/…" {...register('facebookUrl', url)} />}
          </Field>
          <Field label="YouTube" error={formState.errors.youtubeUrl?.message}>
            {(id) => <Input id={id} type="url" placeholder="https://youtube.com/@…" {...register('youtubeUrl', url)} />}
          </Field>
          <Field label="Website" error={formState.errors.websiteUrl?.message} className="md:col-span-2">
            {(id) => <Input id={id} type="url" placeholder="https://…" {...register('websiteUrl', url)} />}
          </Field>
          <fieldset className="md:col-span-2">
            <legend className="mb-2 text-sm font-semibold text-ink">Màu chủ đạo trang công khai</legend>
            <div className="flex flex-wrap gap-2" role="radiogroup">
              {Object.entries(THEME_COLOR).map(([value, t]) => (
                <button
                  key={value}
                  type="button"
                  role="radio"
                  aria-checked={theme === value}
                  onClick={() => setValue('themeColor', value, { shouldDirty: true })}
                  className={`flex min-h-11 items-center gap-2 rounded-full border px-3.5 text-sm font-semibold transition-colors ${
                    theme === value ? 'border-primary bg-primary-soft text-primary' : 'border-line text-ink-muted hover:bg-app'
                  }`}
                >
                  <span className={`size-4 rounded-full ${t.swatch}`} aria-hidden="true" /> {t.label}
                </button>
              ))}
            </div>
          </fieldset>
          <Checkbox
            className="md:col-span-2"
            label="Công khai trang giới thiệu"
            description="Hiện hồ sơ và các lớp bạn chọn công khai."
            {...register('profilePublic')}
          />
          <div className="md:col-span-2">
            <Button type="submit" variant="solid" disabled={update.isPending}>
              Lưu hồ sơ
            </Button>
          </div>
        </form>
      </CardBody>
    </Card>
  )
}

// Settings tab: profile, public page images and experiences.
export default function ProfileSettingsPage() {
  const profile = useTeacherProfile()
  return (
    <div className="flex max-w-4xl flex-col gap-6">
      <Reveal variant="app">
        <QueryState query={profile}>{(p) => <ProfileCard profile={p} />}</QueryState>
      </Reveal>
      {profile.data && (
        <Reveal variant="app">
          <ProfileImagesCard profile={profile.data} />
        </Reveal>
      )}
      <Reveal variant="app">
        <ExperiencesCard />
      </Reveal>
    </div>
  )
}
