import { useState } from 'react'
import ConfirmDialog from '../../../components/ui/ConfirmDialog.jsx'
import { Field, PasswordInput } from '../../../components/ui/Field.jsx'

/**
 * ConfirmDialog that asks for the admin password again before a sensitive change (payment settings). The field is
 * cleared whenever the dialog opens or closes; an empty field shows an error instead of calling onConfirm(password).
 * Like ConfirmDialog it never closes itself — the caller closes it in the mutation's onSuccess.
 */
export default function PasswordConfirmDialog({
  open,
  onClose,
  onConfirm,
  title,
  description,
  confirmLabel = 'Xác nhận',
  tone = 'primary',
  pending = false,
}) {
  const [password, setPassword] = useState('')
  const [error, setError] = useState(null)
  const [wasOpen, setWasOpen] = useState(open)
  // Reset the field on every open/close (state adjusted during render, no effect needed)
  if (wasOpen !== open) {
    setWasOpen(open)
    setPassword('')
    setError(null)
  }
  const submit = () => {
    if (pending) return
    if (!password) {
      setError('Nhập mật khẩu để xác nhận')
      return
    }
    onConfirm(password)
  }
  return (
    <ConfirmDialog
      open={open}
      onClose={onClose}
      onConfirm={submit}
      title={title}
      description={description}
      confirmLabel={pending ? 'Đang xử lý…' : confirmLabel}
      tone={tone}
      pending={pending}
    >
      <Field label="Mật khẩu quản trị" required error={error}>
        {(id) => (
          <PasswordInput
            id={id}
            autoComplete="current-password"
            autoFocus
            value={password}
            disabled={pending}
            onChange={(e) => {
              setPassword(e.target.value)
              if (error) setError(null)
            }}
            onKeyDown={(e) => {
              if (e.key === 'Enter') {
                e.preventDefault()
                submit()
              }
            }}
          />
        )}
      </Field>
    </ConfirmDialog>
  )
}
