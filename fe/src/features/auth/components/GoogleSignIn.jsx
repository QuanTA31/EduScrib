import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { toast } from 'sonner'
import { GraduationCap, School } from 'lucide-react'
import Modal from '../../../components/ui/Modal.jsx'
import { useAuthConfig, useGoogleLogin } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { homeFor } from '../../../stores/authStore.js'

const GIS_SRC = 'https://accounts.google.com/gsi/client'
let gisPromise = null

function loadGis() {
  if (window.google?.accounts?.id) return Promise.resolve()
  if (!gisPromise) {
    gisPromise = new Promise((resolve, reject) => {
      const script = document.createElement('script')
      script.src = GIS_SRC
      script.async = true
      script.onload = resolve
      script.onerror = () => {
        gisPromise = null
        reject(new Error('Không tải được Google'))
      }
      document.head.appendChild(script)
    })
  }
  return gisPromise
}

/**
 * "Tiếp tục với Google" (Google Identity Services). Hidden when the server has no Google client id.
 * First sign-in without an account asks for the role (or uses `role` from the register page).
 */
export default function GoogleSignIn({ role, dividerLabel = 'hoặc' }) {
  const config = useAuthConfig()
  const clientId = config.data?.googleClientId
  const container = useRef(null)
  const google = useGoogleLogin()
  const navigate = useNavigate()
  const [pending, setPending] = useState(null) // { credential, googleName, googleEmail }

  const finish = (result) => {
    if (result.signUpRequired) return
    navigate(homeFor(result.user), { replace: true })
  }

  const submit = (credential, chosenRole) =>
    google.mutate(
      { credential, role: chosenRole ?? null },
      {
        onSuccess: (result) => {
          if (result.signUpRequired) {
            if (role) return submit(credential, role)
            return setPending({ credential, ...result })
          }
          setPending(null)
          finish(result)
        },
        onError: (e) => toast.error(errorMessage(e, 'Đăng nhập Google không thành công')),
      },
    )

  const submitRef = useRef(submit)
  useEffect(() => {
    submitRef.current = submit
  })

  useEffect(() => {
    if (!clientId || !container.current) return undefined
    let cancelled = false
    loadGis()
      .then(() => {
        if (cancelled || !container.current) return
        window.google.accounts.id.initialize({
          client_id: clientId,
          callback: ({ credential }) => submitRef.current(credential),
          ux_mode: 'popup',
        })
        window.google.accounts.id.renderButton(container.current, {
          theme: 'outline',
          size: 'large',
          text: 'continue_with',
          shape: 'pill',
          locale: 'vi',
          width: Math.min(container.current.offsetWidth || 320, 400),
        })
      })
      .catch(() => {})
    return () => {
      cancelled = true
    }
  }, [clientId])

  if (!clientId) return null

  return (
    <>
      <div ref={container} className="flex min-h-11 w-full justify-center" aria-label="Đăng nhập bằng Google" />
      <div className="my-6 flex items-center gap-4 text-xs font-semibold tracking-[0.08em] text-ink-muted uppercase">
        <span className="h-px flex-1 bg-line" /> {dividerLabel} <span className="h-px flex-1 bg-line" />
      </div>
      <Modal
        open={!!pending}
        onClose={() => setPending(null)}
        size="sm"
        title="Tạo tài khoản mới"
        subtitle={pending ? `${pending.googleEmail} chưa có tài khoản EduScrib. Bạn là…` : ''}
      >
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          {[
            { value: 'TEACHER', label: 'Giáo viên', hint: 'Quản lý lớp, lịch, học phí', icon: School },
            { value: 'STUDENT', label: 'Học viên', hint: 'Xem lịch, điểm, học phí', icon: GraduationCap },
          ].map((option) => (
            <button
              key={option.value}
              type="button"
              disabled={google.isPending}
              onClick={() => submit(pending.credential, option.value)}
              className="flex min-h-24 flex-col items-start gap-1 rounded-2xl border border-line p-4 text-left transition-colors hover:border-primary hover:bg-primary-soft disabled:opacity-50"
            >
              <option.icon className="size-5 text-primary" strokeWidth={1.5} />
              <span className="font-semibold">{option.label}</span>
              <span className="text-xs text-ink-muted">{option.hint}</span>
            </button>
          ))}
        </div>
      </Modal>
    </>
  )
}
