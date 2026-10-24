import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useLocation, useNavigate } from 'react-router'
import { toast } from 'sonner'
import { AlertCircle, ArrowRight, GraduationCap, Info, Mail, Presentation, ShieldCheck, UserRound } from 'lucide-react'
import AuthLayout, { AuthCard } from './AuthLayout.jsx'
import Button from '../../components/ui/Button.jsx'
import Segmented from '../../components/ui/Segmented.jsx'
import { Field, Input, PasswordInput } from '../../components/ui/Field.jsx'
import GoogleSignIn from '../../features/auth/components/GoogleSignIn.jsx'
import { useLogin, useVerifyTwoFactor } from '../../features/auth/api.js'
import { errorMessage } from '../../lib/api.js'
import { homeFor, HOME_BY_ROLE } from '../../stores/authStore.js'

// Local demo accounts created by the backend dev seeder (shown only in development builds)
const DEMO_ACCOUNTS = [
  { label: 'Giáo viên (cô Hà)', identifier: 'gv.ha@eduscrib.local', password: 'Teacher@123' },
  { label: 'Giáo viên (thầy Đức)', identifier: 'gv.duc@eduscrib.local', password: 'Teacher@123' },
  { label: 'Học viên – tên đăng nhập', identifier: 'minhanh', password: 'Student@123' },
  { label: 'Học viên – email', identifier: 'hs.linh@eduscrib.local', password: 'Student@123' },
  { label: 'Học viên lớp gói buổi', identifier: 'giahuy', password: 'Student@123' },
  { label: 'Học viên chưa vào lớp', identifier: 'hocvienmoi', password: 'Student@123' },
  { label: 'Quản trị viên', identifier: 'admin@eduscrib.local', password: 'Admin@123' },
]

// Both roles share one login endpoint; the tab only adapts labels and hints
const AUDIENCES = [
  { value: 'TEACHER', label: 'Giáo viên', icon: Presentation },
  { value: 'STUDENT', label: 'Học viên', icon: GraduationCap },
]

/** Second step for accounts with an authenticator app (the admin). */
function TwoFactorStep({ challengeToken, onDone, onBack }) {
  const verify = useVerifyTwoFactor()
  const { register, handleSubmit, formState } = useForm({ defaultValues: { code: '' } })
  return (
    <AuthCard
      icon={ShieldCheck}
      chip="Bước 2/2 · Xác thực 2 lớp"
      title="Nhập mã xác thực"
      description="Mở ứng dụng xác thực (Google Authenticator, Microsoft Authenticator…) và nhập mã 6 số, hoặc dùng một mã khôi phục."
    >
      <form
        className="flex flex-col gap-5"
        noValidate
        onSubmit={handleSubmit(({ code }) =>
          verify.mutate({ challengeToken, code: code.trim() }, { onSuccess: onDone, onError: (e) => toast.error(errorMessage(e)) }),
        )}
      >
        <Field label="Mã xác thực" error={formState.errors.code?.message} required>
          {(id) => (
            <Input
              id={id}
              autoFocus
              inputMode="numeric"
              autoComplete="one-time-code"
              placeholder="000000"
              className="py-3.5 text-center text-2xl font-bold tracking-[0.5em] md:text-2xl"
              {...register('code', { required: 'Nhập mã xác thực' })}
            />
          )}
        </Field>
        <Button type="submit" size="lg" className="w-full" disabled={verify.isPending}>
          Xác nhận & đăng nhập <ArrowRight className="size-5" strokeWidth={2} />
        </Button>
        <Button variant="ghost" onClick={onBack}>
          Quay lại đăng nhập
        </Button>
      </form>
    </AuthCard>
  )
}

export default function LoginPage() {
  const { register, handleSubmit, setValue, formState } = useForm({ defaultValues: { identifier: '', password: '' } })
  const login = useLogin()
  const navigate = useNavigate()
  const location = useLocation()
  const [challenge, setChallenge] = useState(null)
  const [audience, setAudience] = useState('TEACHER')
  const [failure, setFailure] = useState(null)
  const isStudent = audience === 'STUDENT'

  const goHome = ({ user }) => {
    const from = location.state?.from
    const home = homeFor(user)
    navigate(home === HOME_BY_ROLE[user.role] && from?.startsWith(home) ? from : home, { replace: true })
  }

  const onSubmit = (values) => {
    setFailure(null)
    login.mutate(values, {
      onSuccess: (result) => (result.twoFactorRequired ? setChallenge(result.challengeToken) : goHome(result)),
      onError: (error) => setFailure(errorMessage(error, 'Đăng nhập không thành công')),
    })
  }

  if (challenge) {
    return <TwoFactorStep challengeToken={challenge} onDone={goHome} onBack={() => setChallenge(null)} />
  }

  return (
    <AuthLayout title="Chào mừng bạn quay lại" description="Đăng nhập để vào lớp học, lịch dạy và tiến độ học tập của bạn.">
      <Segmented options={AUDIENCES} value={audience} onChange={setAudience} label="Bạn là" block className="mb-6" />
      <GoogleSignIn />
      <form onSubmit={handleSubmit(onSubmit)} className="flex flex-col gap-5" noValidate>
        {/* The student-only hint and the note at the bottom of the form stay in the layout for teachers too
            (invisible, opacity only): the card is vertically centred, so a change of height would make it jump. */}
        <Field
          label={isStudent ? 'Tên đăng nhập hoặc email' : 'Email'}
          error={formState.errors.identifier?.message}
          hint={
            <span className={`transition-opacity duration-200 motion-reduce:transition-none ${isStudent ? 'opacity-100' : 'opacity-0'}`} aria-hidden={!isStudent}>
              Phụ huynh đăng nhập bằng tài khoản của con
            </span>
          }
          required
        >
          {(id) => (
            <Input
              id={id}
              icon={isStudent ? UserRound : Mail}
              autoComplete="username"
              autoCapitalize="none"
              placeholder={isStudent ? 'vd. minhanh' : 'ten@email.com'}
              {...register('identifier', { required: isStudent ? 'Vui lòng nhập tên đăng nhập hoặc email' : 'Vui lòng nhập email' })}
            />
          )}
        </Field>
        <div className="flex flex-col gap-1.5">
          <div className="flex items-center justify-between">
            <label htmlFor="login-password" className="text-sm font-semibold text-ink">
              Mật khẩu<span className="text-danger"> *</span>
            </label>
            <Link to="/forgot-password" className="inline-flex min-h-11 items-center md:min-h-0 text-sm font-semibold text-primary hover:underline">
              Quên mật khẩu?
            </Link>
          </div>
          <PasswordInput
            id="login-password"
            autoComplete="current-password"
            placeholder="••••••••"
            {...register('password', { required: 'Vui lòng nhập mật khẩu' })}
          />
          {formState.errors.password && (
            <p className="text-xs text-danger" role="alert">
              {formState.errors.password.message}
            </p>
          )}
        </div>
        {failure && (
          <p className="flex items-center gap-2 rounded-xl border border-danger/20 bg-danger/5 px-4 py-3 text-sm font-medium text-danger" role="alert">
            <AlertCircle className="size-[18px] shrink-0" strokeWidth={2} /> {failure}
          </p>
        )}
        <Button type="submit" size="lg" className="w-full" disabled={login.isPending}>
          {login.isPending ? 'Đang đăng nhập…' : 'Đăng nhập'} <ArrowRight className="size-5" strokeWidth={2} />
        </Button>
        <p className="text-center text-base text-ink-muted">
          Chưa có tài khoản?{' '}
          <Link to="/register" className="inline-flex min-h-11 items-center md:min-h-0 font-bold text-primary hover:underline">
            Đăng ký ngay
          </Link>
        </p>
        <p
          className={`flex gap-2 rounded-xl bg-primary-soft/60 px-4 py-3 text-xs leading-relaxed text-ink-muted transition-opacity duration-200 motion-reduce:transition-none ${
            isStudent ? 'opacity-100' : 'opacity-0'
          }`}
          aria-hidden={!isStudent}
        >
          <Info className="mt-px size-4 shrink-0 text-primary" strokeWidth={2} />
          Không có email? Hãy nhờ thầy cô cấp mật khẩu tạm cho bạn.
        </p>
      </form>

      {import.meta.env.DEV && (
        // Compact chips (label only, identifier in the tooltip) so the dev block doesn't push the page past one screen
        <div className="mt-6 rounded-2xl border border-dashed border-line bg-paper p-3 short:mt-4">
          <p className="flex items-center gap-2 text-xs font-bold uppercase tracking-[0.06em] text-ink-muted">
            <span className="size-2 rounded-full bg-success" aria-hidden="true" /> Tài khoản demo (môi trường dev)
          </p>
          <ul className="mt-2 flex flex-wrap gap-1.5">
            {DEMO_ACCOUNTS.map((account) => (
              <li key={account.identifier}>
                <button
                  type="button"
                  title={account.identifier}
                  onClick={() => {
                    setValue('identifier', account.identifier)
                    setValue('password', account.password)
                  }}
                  className="min-h-11 rounded-full border border-line px-3 text-xs font-semibold text-ink transition-colors hover:border-primary/40 hover:bg-primary-soft/40 md:min-h-8"
                >
                  {account.label}
                </button>
              </li>
            ))}
          </ul>
        </div>
      )}
    </AuthLayout>
  )
}
