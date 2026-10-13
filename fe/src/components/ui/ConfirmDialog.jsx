import Modal from './Modal.jsx'
import Button from './Button.jsx'

/**
 * Confirmation dialog for dangerous or money-related actions (replaces window.confirm). Wraps Modal, so it is a
 * bottom sheet on mobile. It never closes itself: the caller closes it in the mutation's onSuccess, which keeps the
 * dialog open when the request fails. `children` is optional extra content (reason field, preview...).
 * tone: 'danger' (red confirm button) | 'primary'.
 */
export default function ConfirmDialog({
  open,
  onClose,
  onConfirm,
  title,
  description,
  confirmLabel = 'Xác nhận',
  cancelLabel = 'Huỷ',
  tone = 'danger',
  pending = false,
  children,
}) {
  // While the request runs the dialog cannot be dismissed (Esc, backdrop, X or Cancel)
  const close = pending ? undefined : onClose
  return (
    <Modal
      open={open}
      onClose={close}
      size="sm"
      title={title}
      footer={
        <>
          <Button variant="secondary" disabled={pending} onClick={onClose}>
            {cancelLabel}
          </Button>
          <Button variant={tone === 'danger' ? 'danger' : 'solid'} disabled={pending} onClick={onConfirm}>
            {confirmLabel}
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-3 text-sm text-ink-muted">
        {description && <div>{description}</div>}
        {children}
      </div>
    </Modal>
  )
}
