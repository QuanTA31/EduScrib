import { useForm } from 'react-hook-form'
import { Navigate, useNavigate } from 'react-router'
import { toast } from 'sonner'
import { ArrowRight, PartyPopper, UserRound } from 'lucide-react'
import { AuthCard } from './AuthLayout.jsx'
import Button from '../../components/ui/Button.jsx'
import { Field, Input } from '../../components/ui/Field.jsx'
import { useCompleteOnboarding } from '../../features/auth/api.js'
import { errorMessage } from '../../lib/api.js'
import { HOME_BY_ROLE, useAuthStore } from '../../stores/authStore.js'

/** Students who sign up with Google choose the name their teachers will see (decided with the user). */
export default function WelcomePage() {
  const user = useAuthStore((s) => s.user)
  const complete = useCompleteOnboarding()
  const navigate = useNavigate()
  const { register, handleSubmit, formState } = useForm({ defaultValues: { displayName: user?.displayName ?? '' } })

  if (!user?.needsDisplayName) return <Navigate to={HOME_BY_ROLE[user?.role] ?? '/login'} replace />

  return (
    <AuthCard
      icon={PartyPopper}
      chip="Bước cuối · Hoàn tất hồ sơ"
      title="Chào mừng bạn đến EduScrib!"
      description="Đặt tên hiển thị để thầy cô nhận ra bạn trong lớp. Bạn có thể đổi lại trong mục Hồ sơ."
    >
      <form
        className="flex flex-col gap-5"
        noValidate
        onSubmit={handleSubmit(({ displayName }) =>
          complete.mutate(displayName.trim(), {
            onSuccess: (me) => navigate(HOME_BY_ROLE[me.role], { replace: true }),
            onError: (e) => toast.error(errorMessage(e)),
          }),
        )}
      >
        <Field label="Tên học viên" hint="Tên của con nếu bạn là phụ huynh. Ví dụ: Nguyễn Minh Anh – lớp 6A" error={formState.errors.displayName?.message} required>
          {(id) => (
            <Input
              id={id}
              icon={UserRound}
              autoFocus
              {...register('displayName', { required: 'Vui lòng nhập tên học viên', maxLength: 100 })}
            />
          )}
        </Field>
        <Button type="submit" size="lg" className="w-full" disabled={complete.isPending}>
          Tiếp tục vào cổng học viên <ArrowRight className="size-5" strokeWidth={2} />
        </Button>
      </form>
    </AuthCard>
  )
}
