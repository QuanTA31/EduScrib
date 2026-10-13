import { useState } from 'react'
import { toast } from 'sonner'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Field, Select } from '../../../components/ui/Field.jsx'
import { useClasses } from '../api.js'
import { errorMessage } from '../../../lib/api.js'

/**
 * Picks another class of the teacher and copies something from it (tuition rule, grade components…).
 * `mutation` takes the source class id; `canCopy(c)` limits the choices; `preview(c)` describes the chosen class.
 */
export default function CopyFromClassModal({ classId, title, subtitle, label, successMessage, mutation, canCopy, preview, onClose }) {
  const classes = useClasses()
  const [sourceId, setSourceId] = useState('')
  const sources = (classes.data ?? []).filter((c) => c.id !== classId && (!canCopy || canCopy(c)))
  const source = sources.find((c) => String(c.id) === sourceId)
  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title={title}
      subtitle={subtitle}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button
            variant="solid"
            disabled={!sourceId || mutation.isPending}
            onClick={() =>
              mutation.mutate(Number(sourceId), {
                onSuccess: () => (toast.success(successMessage), onClose()),
                onError: (e) => toast.error(errorMessage(e)),
              })
            }
          >
            Sao chép
          </Button>
        </>
      }
    >
      <Field label={label}>
        {(id) => (
          <Select id={id} value={sourceId} onChange={(e) => setSourceId(e.target.value)}>
            <option value="">— Chọn lớp —</option>
            {sources.map((c) => (
              <option key={c.id} value={c.id}>
                {c.className}
              </option>
            ))}
          </Select>
        )}
      </Field>
      {source && preview && <p className="mt-3 rounded-2xl bg-[#f1f5f9] p-3 text-sm font-semibold">{preview(source)}</p>}
    </Modal>
  )
}
