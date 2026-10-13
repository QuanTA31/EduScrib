import { useState } from 'react'
import { toast } from 'sonner'
import { AlertTriangle, KeyRound, ShieldCheck, ShieldOff } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge from '../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import { Field, Input } from '../../components/ui/Field.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useDisableTwoFactor, useEnableTwoFactor, useStartTwoFactorSetup } from '../../features/auth/api.js'
import { errorMessage } from '../../lib/api.js'
import { useAuthStore } from '../../stores/authStore.js'

const fail = (e) => toast.error(errorMessage(e))
const groups = (secret) => secret.match(/.{1,4}/g).join(' ')

/** Two-factor sign-in (TOTP) for the single admin account. */
export default function AdminSecurityPage() {
  const user = useAuthStore((s) => s.user)
  const start = useStartTwoFactorSetup()
  const enable = useEnableTwoFactor()
  const disable = useDisableTwoFactor()
  const [setup, setSetup] = useState(null)
  const [code, setCode] = useState('')
  const [recovery, setRecovery] = useState(null)
  const enabled = user?.twoFactorEnabled
  const mandatory = user?.twoFactorMandatory

  return (
    <>
      <PageHeader
        icon={KeyRound}
        eyebrow="Tài khoản quản trị"
        title="Bảo mật & xác thực 2 lớp"
        description={
          mandatory
            ? 'Tài khoản quản trị bắt buộc bật xác thực 2 lớp bằng ứng dụng Google Authenticator, Microsoft Authenticator hoặc tương tự.'
            : 'Tài khoản quản trị duy nhất nên bật xác thực 2 lớp bằng ứng dụng Google Authenticator, Microsoft Authenticator hoặc tương tự.'
        }
      />
      {mandatory && !enabled && (
        <Reveal variant="app" className="mb-5">
          <div role="alert" className="surface flex items-start gap-3 rounded-2xl border-l-4 border-l-warning p-4 md:px-5">
            <AlertTriangle className="mt-0.5 size-5 shrink-0 text-warning" strokeWidth={2} aria-hidden="true" />
            <div className="min-w-0 text-sm">
              <p className="font-semibold text-ink">Bắt buộc bật xác thực 2 lớp trước khi dùng trang quản trị</p>
              <p className="mt-1 text-ink-muted">
                Thiết lập bằng ứng dụng xác thực trên điện thoại, rồi lưu 8 mã khôi phục ở nơi an toàn — đó là cách duy nhất vào lại
                tài khoản khi mất điện thoại.
              </p>
            </div>
          </div>
        </Reveal>
      )}
      <div className="grid grid-cols-1 gap-5 lg:grid-cols-2">
        <Reveal variant="app">
          <Card>
            <CardHeader
              title="Xác thực 2 lớp"
              actions={enabled ? <Badge tone="success">Đang bật</Badge> : <Badge tone="warning">Chưa bật</Badge>}
            />
            <CardBody className="flex flex-col gap-4 text-sm">
              {recovery ? (
                <>
                  <p className="font-medium text-primary">
                    Đã bật. Lưu 8 mã khôi phục này ở nơi an toàn — mỗi mã dùng một lần khi mất điện thoại:
                  </p>
                  <ul className="grid grid-cols-2 gap-2 rounded-md bg-app p-3 font-mono">
                    {recovery.map((c) => (
                      <li key={c}>{c}</li>
                    ))}
                  </ul>
                  <Button
                    variant="secondary"
                    size="sm"
                    onClick={() => navigator.clipboard?.writeText(recovery.join('\n')).then(() => toast.success('Đã sao chép'))}
                  >
                    Sao chép mã khôi phục
                  </Button>
                  <Button variant="solid" size="sm" onClick={() => setRecovery(null)}>
                    Đã lưu
                  </Button>
                </>
              ) : enabled && mandatory ? (
                <p className="text-ink-muted">
                  Mỗi lần đăng nhập cần thêm mã 6 số từ ứng dụng (hoặc một mã khôi phục). Hệ thống bắt buộc xác thực 2 lớp cho tài khoản
                  quản trị nên không thể tắt.
                </p>
              ) : enabled ? (
                <>
                  <p className="text-ink-muted">
                    Mỗi lần đăng nhập cần thêm mã 6 số từ ứng dụng. Để tắt, nhập mã hiện tại hoặc một mã khôi phục.
                  </p>
                  <Field label="Mã xác thực">
                    {(id) => (
                      <Input
                        id={id}
                        value={code}
                        inputMode="numeric"
                        autoComplete="one-time-code"
                        onChange={(e) => setCode(e.target.value)}
                      />
                    )}
                  </Field>
                  <Button
                    variant="danger-ghost"
                    size="sm"
                    disabled={!code || disable.isPending}
                    onClick={() =>
                      disable.mutate(code, { onSuccess: () => (toast.success('Đã tắt xác thực 2 lớp'), setCode('')), onError: fail })
                    }
                  >
                    <ShieldOff className="size-4" strokeWidth={1.5} /> Tắt xác thực 2 lớp
                  </Button>
                </>
              ) : setup ? (
                <>
                  <ol className="list-decimal space-y-1 pl-5 text-ink-muted">
                    <li>Mở ứng dụng xác thực → Thêm tài khoản → Nhập khoá thiết lập.</li>
                    <li>Tên tài khoản: EduScrib ({user?.email}). Khoá (dựa trên thời gian):</li>
                  </ol>
                  <p className="rounded-md bg-app px-3 py-2 text-center font-mono text-base font-semibold tracking-wider break-all">
                    {groups(setup.secret)}
                  </p>
                  <details className="text-xs text-ink-muted">
                    <summary className="cursor-pointer">Liên kết otpauth (cho ứng dụng hỗ trợ dán liên kết)</summary>
                    <p className="mt-1 break-all font-mono">{setup.otpauthUri}</p>
                  </details>
                  <Field label="Nhập mã 6 số ứng dụng đang hiện">
                    {(id) => (
                      <Input
                        id={id}
                        value={code}
                        inputMode="numeric"
                        autoComplete="one-time-code"
                        onChange={(e) => setCode(e.target.value)}
                      />
                    )}
                  </Field>
                  <Button
                    variant="solid"
                    size="sm"
                    disabled={code.length < 6 || enable.isPending}
                    onClick={() =>
                      enable.mutate(code.trim(), {
                        onSuccess: (r) => (setRecovery(r.recoveryCodes), setSetup(null), setCode('')),
                        onError: fail,
                      })
                    }
                  >
                    <ShieldCheck className="size-4" strokeWidth={1.5} /> Xác nhận và bật
                  </Button>
                </>
              ) : (
                <>
                  <p className="text-ink-muted">Khi bật, kẻ lấy được mật khẩu vẫn không đăng nhập được nếu không có điện thoại của bạn.</p>
                  <Button
                    variant="solid"
                    size="sm"
                    disabled={start.isPending}
                    onClick={() => start.mutate(undefined, { onSuccess: setSetup, onError: fail })}
                  >
                    <ShieldCheck className="size-4" strokeWidth={1.5} /> Bắt đầu thiết lập
                  </Button>
                </>
              )}
            </CardBody>
          </Card>
        </Reveal>
        <Reveal variant="app">
          <Card>
            <CardHeader title="Mật khẩu" />
            <CardBody className="flex flex-col gap-3 text-sm text-ink-muted">
              <p>
                Tài khoản quản trị không thể bị xoá hay khoá hẳn, nhưng nhập sai mật khẩu hoặc mã xác thực 5 lần liên tiếp sẽ tạm khoá 15
                phút. Hãy dùng mật khẩu dài, không dùng lại ở nơi khác.
              </p>
              <p>Quên mật khẩu: không đặt lại qua email được — khôi phục trên máy chủ bằng biến ADMIN_RESET_PASSWORD.</p>
              <Button variant="secondary" size="sm" to="/change-password">
                Đổi mật khẩu
              </Button>
            </CardBody>
          </Card>
        </Reveal>
      </div>
    </>
  )
}
