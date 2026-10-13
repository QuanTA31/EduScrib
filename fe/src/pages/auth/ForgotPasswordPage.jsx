import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { Info, KeyRound, Mail, MailCheck, Send } from 'lucide-react'
import { AuthCard } from './AuthLayout.jsx'
import Button from '../../components/ui/Button.jsx'
import { Field, Input } from '../../components/ui/Field.jsx'
import { useForgotPassword } from '../../features/auth/api.js'
import { errorMessage } from '../../lib/api.js'

export default function ForgotPasswordPage() {
  const forgot = useForgotPassword()
  const [sentTo, setSentTo] = useState(null)
  const { register, handleSubmit, formState } = useForm({ defaultValues: { email: '' } })
  const send = (email) => forgot.mutate(email, { onSuccess: () => setSentTo(email), onError: (e) => toast.error(errorMessage(e)) })

  if (sentTo) {
    return (
      <AuthCard
        tone="success"
        icon={MailCheck}
        title="Kiểm tra hộp thư"
        description={`Nếu ${sentTo} có tài khoản EduScrib, bạn sẽ nhận được liên kết đặt lại mật khẩu trong vài phút.`}
        back={{ to: '/login', label: 'Quay lại đăng nhập' }}
      >
        <p className="rounded-xl bg-[#f1f5f9] px-4 py-3 text-sm text-ink-muted">
          Liên kết có hiệu lực 60 phút và chỉ dùng được một lần. Nhớ xem cả hộp thư rác.
        </p>
        <Button variant="soft" className="mt-5 w-full" disabled={forgot.isPending} onClick={() => send(sentTo)}>
          <Send className="size-4" strokeWidth={2} /> Gửi lại liên kết
        </Button>
      </AuthCard>
    )
  }

  return (
    <AuthCard
      icon={KeyRound}
      title="Quên mật khẩu?"
      description="Nhập email đã đăng ký, chúng tôi sẽ gửi liên kết để bạn đặt mật khẩu mới."
      back={{ to: '/login', label: 'Quay lại đăng nhập' }}
    >
      <form className="flex flex-col gap-5" noValidate onSubmit={handleSubmit(({ email }) => send(email.trim()))}>
        <Field label="Email" error={formState.errors.email?.message} required>
          {(id) => (
            <Input
              id={id}
              icon={Mail}
              type="email"
              autoComplete="email"
              placeholder="ten@email.com"
              {...register('email', { required: 'Vui lòng nhập email' })}
            />
          )}
        </Field>
        <Button type="submit" size="lg" className="w-full" disabled={forgot.isPending}>
          <Send className="size-5" strokeWidth={2} /> Gửi liên kết đặt lại
        </Button>
        <p className="flex gap-2.5 rounded-xl bg-primary-soft/60 px-4 py-3 text-sm leading-relaxed text-ink-muted">
          <Info className="mt-0.5 size-4 shrink-0 text-primary" strokeWidth={2} />
          Học viên đăng nhập bằng tên đăng nhập (không có email): hãy nhờ giáo viên đặt mật khẩu tạm cho bạn.
        </p>
      </form>
    </AuthCard>
  )
}
