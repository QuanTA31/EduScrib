import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useNavigate } from 'react-router'
import { toast } from 'sonner'
import { ArrowRight, AtSign, Check, GraduationCap, Lightbulb, Mail, Presentation, UserRound } from 'lucide-react'
import AuthLayout from './AuthLayout.jsx'
import GoogleSignIn from '../../features/auth/components/GoogleSignIn.jsx'
import Button from '../../components/ui/Button.jsx'
import Segmented from '../../components/ui/Segmented.jsx'
import { Field, Input, PasswordInput, PasswordStrength } from '../../components/ui/Field.jsx'
import { useRegisterStudent, useRegisterTeacher } from '../../features/auth/api.js'
import { errorMessage } from '../../lib/api.js'

const PASSWORD_RULES = { required: 'Vui lòng nhập mật khẩu', minLength: { value: 8, message: 'Mật khẩu tối thiểu 8 ký tự' } }

const ROLES = [
  { value: 'TEACHER', title: 'Tôi là giáo viên / gia sư', text: 'Quản lý lớp học, bảng điểm & học phí', icon: Presentation },
  { value: 'STUDENT', title: 'Tôi là học viên / phụ huynh', text: 'Xem lịch học, làm bài & đóng học phí', icon: GraduationCap },
]

function PasswordFields({ register, watch, errors }) {
  return (
    <>
      <Field label="Mật khẩu" error={errors.password?.message} required>
        {(id) => (
          <div className="flex flex-col gap-2">
            <PasswordInput id={id} autoComplete="new-password" placeholder="Tối thiểu 8 ký tự" {...register('password', PASSWORD_RULES)} />
            <PasswordStrength value={watch('password')} />
          </div>
        )}
      </Field>
      <Field label="Nhập lại mật khẩu" error={errors.confirm?.message} required>
        {(id) => (
          <PasswordInput
            id={id}
            autoComplete="new-password"
            placeholder="Nhập lại mật khẩu"
            {...register('confirm', { validate: (v) => v === watch('password') || 'Mật khẩu nhập lại không khớp' })}
          />
        )}
      </Field>
    </>
  )
}

function TeacherForm() {
  const { register, handleSubmit, watch, formState } = useForm()
  const mutation = useRegisterTeacher()
  const navigate = useNavigate()
  const onSubmit = ({ fullName, email, password }) =>
    mutation.mutate(
      { fullName, email, password },
      {
        onSuccess: () => navigate('/app', { replace: true }),
        onError: (error) => toast.error(errorMessage(error)),
      },
    )
  return (
    <form onSubmit={handleSubmit(onSubmit)} className="flex flex-col gap-5" noValidate>
      <Field label="Họ và tên" error={formState.errors.fullName?.message} required>
        {(id) => (
          <Input
            id={id}
            icon={UserRound}
            autoComplete="name"
            placeholder="Ví dụ: Cô Nguyễn Thu Hà"
            {...register('fullName', { required: 'Vui lòng nhập họ tên' })}
          />
        )}
      </Field>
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
      <PasswordFields register={register} watch={watch} errors={formState.errors} />
      <Button type="submit" size="lg" className="mt-1 w-full" disabled={mutation.isPending}>
        {mutation.isPending ? 'Đang tạo tài khoản…' : 'Tạo tài khoản giáo viên'} <ArrowRight className="size-5" strokeWidth={2} />
      </Button>
    </form>
  )
}

function StudentForm() {
  const [useEmail, setUseEmail] = useState(false)
  const { register, handleSubmit, watch, formState } = useForm()
  const mutation = useRegisterStudent()
  const navigate = useNavigate()
  const onSubmit = ({ displayName, login, password }) =>
    mutation.mutate(
      { displayName, password, ...(useEmail ? { email: login } : { username: login.toLowerCase() }) },
      {
        onSuccess: () => navigate('/learn/join', { replace: true }),
        onError: (error) => toast.error(errorMessage(error)),
      },
    )
  return (
    <form onSubmit={handleSubmit(onSubmit)} className="flex flex-col gap-5" noValidate>
      <Field label="Tên học viên" hint="Tên của con nếu bạn là phụ huynh — thầy cô dùng tên này để nhận ra học viên" error={formState.errors.displayName?.message} required>
        {(id) => (
          <Input
            id={id}
            icon={UserRound}
            placeholder="Ví dụ: Nguyễn Minh Anh"
            {...register('displayName', { required: 'Vui lòng nhập tên học viên' })}
          />
        )}
      </Field>
      <div className="flex flex-col gap-2">
        <p className="text-sm font-semibold text-ink">Đăng nhập bằng</p>
        <Segmented
          block
          label="Cách đăng nhập"
          value={useEmail}
          onChange={setUseEmail}
          options={[
            { value: false, label: 'Tên đăng nhập', icon: AtSign },
            { value: true, label: 'Email', icon: Mail },
          ]}
        />
        {!useEmail && (
          <p className="flex w-fit items-center gap-2 rounded-full bg-accent-soft px-3 py-1 text-xs font-semibold text-accent-strong">
            <Lightbulb className="size-3.5" strokeWidth={2} /> Học viên: dùng tên đăng nhập, email không bắt buộc
          </p>
        )}
      </div>
      <Field
        label={useEmail ? 'Email' : 'Tên đăng nhập'}
        hint={useEmail ? 'Dùng để tự lấy lại mật khẩu' : '4–30 ký tự: chữ thường không dấu, số, dấu chấm, gạch dưới'}
        error={formState.errors.login?.message}
        required
      >
        {(id) => (
          <Input
            id={id}
            icon={useEmail ? Mail : AtSign}
            type={useEmail ? 'email' : 'text'}
            autoCapitalize="none"
            autoComplete="username"
            placeholder={useEmail ? 'ten@email.com' : 'vd. minhanh.6a'}
            {...register('login', {
              required: useEmail ? 'Vui lòng nhập email' : 'Vui lòng nhập tên đăng nhập',
              pattern: useEmail
                ? undefined
                : { value: /^[a-zA-Z0-9._]{4,30}$/, message: 'Chỉ gồm chữ không dấu, số, dấu chấm, gạch dưới (4–30 ký tự)' },
            })}
          />
        )}
      </Field>
      <PasswordFields register={register} watch={watch} errors={formState.errors} />
      <Button type="submit" size="lg" className="mt-1 w-full" disabled={mutation.isPending}>
        {mutation.isPending ? 'Đang tạo tài khoản…' : 'Tạo tài khoản học viên'} <ArrowRight className="size-5" strokeWidth={2} />
      </Button>
      <p className="text-xs leading-relaxed text-ink-muted">
        Phụ huynh dùng chung tài khoản của học viên. Sau khi tạo tài khoản, nhập mã lớp thầy cô gửi để xin vào lớp.
      </p>
    </form>
  )
}

export default function RegisterPage() {
  const [role, setRole] = useState('TEACHER')
  return (
    <AuthLayout
      title="Tạo tài khoản mới"
      description="Đăng ký nhanh để dùng EduScrib miễn phí."
      panel={{
        headline: 'Bắt đầu hành trình',
        highlight: 'giảng dạy chuyên nghiệp',
        description: 'Điểm danh, quản lý lớp, tổ chức bài kiểm tra và thu học phí chỉ trong vài phút mỗi ngày.',
      }}
    >
      <p className="mb-3 text-sm font-semibold text-ink">
        Chọn vai trò của bạn<span className="text-danger"> *</span>
      </p>
      <div className="mb-6 grid grid-cols-1 gap-3 sm:grid-cols-2" role="radiogroup" aria-label="Vai trò">
        {ROLES.map((option) => {
          const active = role === option.value
          return (
            <button
              key={option.value}
              type="button"
              role="radio"
              aria-checked={active}
              onClick={() => setRole(option.value)}
              className={`relative flex flex-col items-start gap-3 rounded-2xl border-2 p-4 text-left transition-colors sm:p-5 ${
                active ? 'border-primary bg-primary-soft/50' : 'border-line bg-paper hover:border-primary/30'
              }`}
            >
              <span
                className={`inline-flex size-11 items-center justify-center rounded-xl ${active ? 'bg-primary text-white' : 'bg-[#f1f5f9] text-ink-muted'}`}
              >
                <option.icon className="size-5" strokeWidth={1.75} aria-hidden="true" />
              </span>
              <span>
                <span className="block font-bold text-ink">{option.title}</span>
                <span className="mt-0.5 block text-sm text-ink-muted">{option.text}</span>
              </span>
              {active && (
                <span className="absolute top-4 right-4 inline-flex size-6 items-center justify-center rounded-full bg-primary text-white">
                  <Check className="size-4" strokeWidth={2.5} aria-hidden="true" />
                </span>
              )}
            </button>
          )
        })}
      </div>
      <GoogleSignIn key={role} role={role} dividerLabel="hoặc đăng ký bằng email" />
      {role === 'TEACHER' ? <TeacherForm /> : <StudentForm />}
      <p className="mt-6 text-center text-base text-ink-muted">
        Đã có tài khoản?{' '}
        <Link to="/login" className="inline-flex min-h-11 items-center md:min-h-0 font-bold text-primary hover:underline">
          Đăng nhập ngay
        </Link>
      </p>
    </AuthLayout>
  )
}
