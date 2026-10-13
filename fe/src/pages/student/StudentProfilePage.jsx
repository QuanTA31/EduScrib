import { useMemo } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { UserRound } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import { Field, Input } from '../../components/ui/Field.jsx'
import { QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useStudentProfile, useUpdateStudentProfile } from '../../features/student/api.js'
import { errorMessage } from '../../lib/api.js'
import CalendarFeedCard from '../../features/auth/components/CalendarFeedCard.jsx'
import DataDeletionCard from '../../features/auth/components/DataDeletionCard.jsx'

function ProfileForm({ profile }) {
  const update = useUpdateStudentProfile()
  const values = useMemo(() => ({ displayName: profile.displayName, guardianEmail: profile.guardianEmail ?? '' }), [profile])
  const { register, handleSubmit, formState } = useForm({ values })
  const onSubmit = (v) =>
    update.mutate(
      { displayName: v.displayName, guardianEmail: v.guardianEmail || null },
      { onSuccess: () => toast.success('Đã lưu'), onError: (e) => toast.error(errorMessage(e)) },
    )
  return (
    <form onSubmit={handleSubmit(onSubmit)} className="flex flex-col gap-4" noValidate>
      <Field
        label="Tên hiển thị"
        required
        hint="Thầy cô nhìn thấy tên này. Nếu lớp đã có bạn trùng tên, hãy thêm chi tiết (VD: Minh A)."
        error={formState.errors.displayName && 'Nhập tên hiển thị'}
      >
        {(id) => <Input id={id} {...register('displayName', { required: true })} />}
      </Field>
      <Field label="Email phụ huynh" hint="Tuỳ chọn: để phụ huynh nhận thông báo học phí qua email">
        {(id) => <Input id={id} type="email" {...register('guardianEmail')} />}
      </Field>
      <Button type="submit" variant="solid" disabled={update.isPending} className="self-start">
        Lưu thay đổi
      </Button>
    </form>
  )
}

export default function StudentProfilePage() {
  const profile = useStudentProfile()
  return (
    <>
      <PageHeader icon={UserRound} eyebrow="Cổng học viên"
        title="Hồ sơ cá nhân" description="Phụ huynh và học viên dùng chung tài khoản này." />
      <QueryState query={profile}>
        {(p) => (
          <div className="grid grid-cols-1 gap-5 lg:grid-cols-3">
            <Reveal variant="app" className="lg:col-span-2">
              <Card>
                <CardHeader title="Thông tin" />
                <CardBody>
                  <ProfileForm profile={p} />
                </CardBody>
              </Card>
            </Reveal>
            <div className="flex flex-col gap-5">
              <Reveal variant="app">
                <Card>
                  <CardHeader title="Đăng nhập" />
                  <CardBody className="flex flex-col gap-3 text-sm">
                    <p>
                      <span className="text-ink-muted">Bằng: </span>
                      {p.loginMethod === 'EMAIL' ? `Email ${p.email}` : `Tên đăng nhập ${p.username}`}
                    </p>
                    <p className="text-xs text-ink-muted">
                      {p.loginMethod === 'EMAIL'
                        ? 'Quên mật khẩu: dùng email để lấy lại.'
                        : 'Không có email: nếu quên mật khẩu, nhờ thầy cô đặt lại mật khẩu tạm.'}
                    </p>
                    <Button variant="secondary" size="sm" to="/change-password">
                      Đổi mật khẩu
                    </Button>
                  </CardBody>
                </Card>
              </Reveal>
              <Reveal variant="app">
                <CalendarFeedCard description="Lịch học của mọi lớp, tự cập nhật khi thầy cô đổi hay huỷ buổi." />
              </Reveal>
              <Reveal variant="app">
                <DataDeletionCard consequence="Khi xoá, thông tin đăng nhập và liên hệ của bạn bị xoá. Thầy cô vẫn giữ sổ điểm danh, phiếu thu đã ghi để không sai sổ sách." />
              </Reveal>
            </div>
          </div>
        )}
      </QueryState>
    </>
  )
}
