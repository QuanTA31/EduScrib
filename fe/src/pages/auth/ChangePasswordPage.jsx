import { useForm, useWatch } from 'react-hook-form'
import { useNavigate } from 'react-router'
import { toast } from 'sonner'
import { AlertCircle, ArrowRight, KeyRound, LockKeyhole, ShieldCheck } from 'lucide-react'
import { AuthCard } from './AuthLayout.jsx'
import Button from '../../components/ui/Button.jsx'
import { Field, PasswordInput, PasswordStrength } from '../../components/ui/Field.jsx'
import { useChangePassword, useLogout } from '../../features/auth/api.js'
import { errorMessage } from '../../lib/api.js'
import { HOME_BY_ROLE, useAuthStore } from '../../stores/authStore.js'

export default function ChangePasswordPage() {
  const user = useAuthStore((s) => s.user)
  const forced = user?.mustChangePassword
  const { register, control, handleSubmit, formState } = useForm()
  const newPassword = useWatch({ control, name: 'newPassword' })
  const mutation = useChangePassword()
  const logout = useLogout()
  const navigate = useNavigate()

  const onSubmit = ({ currentPassword, newPassword }) =>
    mutation.mutate(
      { currentPassword: forced ? null : currentPassword, newPassword },
      {
        onSuccess: () => {
          toast.success('Đã đổi mật khẩu')
          navigate(HOME_BY_ROLE[user.role], { replace: true })
        },
        onError: (error) => toast.error(errorMessage(error)),
      },
    )

  return (
    <AuthCard
      icon={forced ? LockKeyhole : KeyRound}
      chip={forced ? 'Bước bắt buộc · Không thể bỏ qua' : undefined}
      chipIcon={AlertCircle}
      title={forced ? `Chào mừng ${user?.displayName ?? ''}!` : 'Đổi mật khẩu'}
      description={
        forced
          ? 'Thầy cô đã tạo tài khoản và cấp mật khẩu tạm cho bạn. Hãy đặt mật khẩu riêng trước khi vào lớp.'
          : 'Mật khẩu mới có hiệu lực ngay; các phiên đăng nhập khác sẽ bị đăng xuất.'
      }
    >
      <form onSubmit={handleSubmit(onSubmit)} className="flex flex-col gap-5" noValidate>
        {!forced && (
          <Field label="Mật khẩu hiện tại" error={formState.errors.currentPassword?.message} required>
            {(id) => (
              <PasswordInput
                id={id}
                autoComplete="current-password"
                {...register('currentPassword', { required: 'Vui lòng nhập mật khẩu hiện tại' })}
              />
            )}
          </Field>
        )}
        <Field label="Mật khẩu mới" error={formState.errors.newPassword?.message} required>
          {(id) => (
            <div className="flex flex-col gap-2">
              <PasswordInput
                id={id}
                autoComplete="new-password"
                placeholder="Tối thiểu 8 ký tự"
                {...register('newPassword', {
                  required: 'Vui lòng nhập mật khẩu mới',
                  minLength: { value: 8, message: 'Tối thiểu 8 ký tự' },
                })}
              />
              <PasswordStrength value={newPassword} />
            </div>
          )}
        </Field>
        <Field label="Xác nhận mật khẩu mới" error={formState.errors.confirm?.message} required>
          {(id) => (
            <PasswordInput
              id={id}
              autoComplete="new-password"
              placeholder="Gõ lại chính xác mật khẩu mới"
              {...register('confirm', { validate: (v, values) => v === values.newPassword || 'Mật khẩu nhập lại không khớp' })}
            />
          )}
        </Field>
        {forced && user?.username && (
          <p className="flex gap-2.5 rounded-xl bg-primary-soft/60 px-4 py-3 text-sm leading-relaxed text-ink-muted">
            <ShieldCheck className="mt-0.5 size-4 shrink-0 text-primary" strokeWidth={2} />
            <span>
              Từ giờ bạn đăng nhập bằng tên <strong className="text-primary">{user.username}</strong> và mật khẩu mới vừa đặt.
            </span>
          </p>
        )}
        <Button type="submit" size="lg" className="w-full" disabled={mutation.isPending}>
          {forced ? 'Hoàn tất & vào cổng học viên' : 'Lưu mật khẩu mới'} <ArrowRight className="size-5" strokeWidth={2} />
        </Button>
        {forced ? (
          <Button variant="ghost" onClick={() => logout.mutate(undefined, { onSettled: () => navigate('/login') })}>
            Đăng xuất
          </Button>
        ) : (
          <Button variant="ghost" onClick={() => navigate(-1)}>
            Quay lại
          </Button>
        )}
      </form>
    </AuthCard>
  )
}
