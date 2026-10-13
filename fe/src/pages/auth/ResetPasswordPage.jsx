import { useForm, useWatch } from 'react-hook-form'
import { useNavigate, useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { Hourglass, MailPlus, RefreshCcw, ShieldCheck } from 'lucide-react'
import { AuthCard } from './AuthLayout.jsx'
import Button from '../../components/ui/Button.jsx'
import { Field, PasswordInput, PasswordStrength } from '../../components/ui/Field.jsx'
import { useResetPassword } from '../../features/auth/api.js'
import { errorMessage } from '../../lib/api.js'

export default function ResetPasswordPage() {
  const [params] = useSearchParams()
  const token = params.get('token')
  const reset = useResetPassword()
  const navigate = useNavigate()
  const { register, control, handleSubmit, formState } = useForm({ defaultValues: { newPassword: '', confirm: '' } })
  const newPassword = useWatch({ control, name: 'newPassword' })

  if (!token) {
    return (
      <AuthCard
        tone="danger"
        icon={Hourglass}
        title="Liên kết không hợp lệ hoặc đã hết hạn"
        description="Vì an toàn, liên kết đặt lại mật khẩu chỉ có hiệu lực 60 phút và dùng được một lần. Hãy mở đúng liên kết trong email, hoặc yêu cầu gửi lại."
        back={{ to: '/login', label: 'Quay lại đăng nhập' }}
      >
        <Button to="/forgot-password" size="lg" className="w-full">
          <MailPlus className="size-5" strokeWidth={2} /> Yêu cầu gửi lại liên kết
        </Button>
      </AuthCard>
    )
  }

  return (
    <AuthCard
      chip="Xác thực qua liên kết email"
      chipIcon={ShieldCheck}
      title="Tạo mật khẩu mới"
      description="Đặt mật khẩu mới cho tài khoản EduScrib của bạn."
      back={{ to: '/login', label: 'Quay lại đăng nhập' }}
    >
      <form
        className="flex flex-col gap-5"
        noValidate
        onSubmit={handleSubmit(({ newPassword }) =>
          reset.mutate(
            { token, newPassword },
            {
              onSuccess: () => {
                toast.success('Đã đặt mật khẩu mới, hãy đăng nhập lại')
                navigate('/login', { replace: true })
              },
              onError: (e) => toast.error(errorMessage(e)),
            },
          ),
        )}
      >
        <Field label="Mật khẩu mới" error={formState.errors.newPassword?.message} required>
          {(id) => (
            <div className="flex flex-col gap-2">
              <PasswordInput
                id={id}
                autoComplete="new-password"
                placeholder="Tối thiểu 8 ký tự"
                {...register('newPassword', { required: 'Nhập mật khẩu mới', minLength: { value: 8, message: 'Tối thiểu 8 ký tự' } })}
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
              placeholder="Nhập lại mật khẩu vừa tạo"
              {...register('confirm', { validate: (v, values) => v === values.newPassword || 'Mật khẩu nhập lại không khớp' })}
            />
          )}
        </Field>
        <p className="flex gap-2.5 rounded-xl bg-primary-soft/60 px-4 py-3 text-sm leading-relaxed text-ink-muted">
          <ShieldCheck className="mt-0.5 size-4 shrink-0 text-primary" strokeWidth={2} />
          Sau khi cập nhật, mọi phiên đăng nhập khác của bạn sẽ tự động đăng xuất.
        </p>
        <Button type="submit" size="lg" className="w-full" disabled={reset.isPending}>
          <RefreshCcw className="size-5" strokeWidth={2} /> Cập nhật mật khẩu
        </Button>
      </form>
    </AuthCard>
  )
}
