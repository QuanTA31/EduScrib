import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import Modal from '../../../../components/ui/Modal.jsx'
import Button from '../../../../components/ui/Button.jsx'
import { useSaveTest } from '../../api.js'
import { errorMessage } from '../../../../lib/api.js'
import TestSettingsFields from './TestSettingsFields.jsx'
import { testClassIds, testDefaults, testSettingsBody } from './testSettings.js'

/** Settings of an existing test (questions are edited in the "Đề thi" tab; new tests use the wizard). */
function TestForm({ test, onClose }) {
  const save = useSaveTest()
  const [classIds, setClassIds] = useState(() => testClassIds(test))
  const toggleClass = (id) => setClassIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]))
  const { register, handleSubmit, formState, watch } = useForm({ defaultValues: testDefaults(test) })

  const onSubmit = (v) =>
    save.mutate(
      { id: test.summary.id, ...testSettingsBody(v, classIds) },
      {
        onSuccess: () => (toast.success('Đã lưu cài đặt bài thi'), onClose()),
        onError: (e) => toast.error(errorMessage(e)),
      },
    )

  return (
    <Modal
      open
      onClose={onClose}
      size="md"
      title="Cài đặt bài thi"
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)} disabled={save.isPending}>
            Lưu
          </Button>
        </>
      }
    >
      <form noValidate onSubmit={handleSubmit(onSubmit)}>
        <TestSettingsFields register={register} watch={watch}errors={formState.errors} classIds={classIds} onToggleClass={toggleClass} />
      </form>
    </Modal>
  )
}

export default function TestFormModal({ open, test, onClose }) {
  if (!open || !test) return null
  return <TestForm key={test.summary.id} test={test} onClose={onClose} />
}
