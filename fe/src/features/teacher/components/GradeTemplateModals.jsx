import { useState } from 'react'
import { toast } from 'sonner'
import { LayoutTemplate, Trash2 } from 'lucide-react'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Field, Input } from '../../../components/ui/Field.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { useApplyGradeTemplate, useDeleteGradeTemplate, useGradeTemplates, useSaveGradeTemplate } from '../gradeTemplateApi.js'
import { errorMessage } from '../../../lib/api.js'
import { date, score } from '../../../lib/format.js'

const fail = (e) => toast.error(errorMessage(e))

/** Saves the current grade book structure of a class as a named template. */
export function SaveGradeTemplateModal({ classId, defaultName, onClose }) {
  const save = useSaveGradeTemplate(classId)
  const [name, setName] = useState(defaultName ?? '')
  const submit = (e) => {
    e.preventDefault()
    save.mutate(name.trim(), { onSuccess: () => (toast.success('Đã lưu mẫu bảng điểm'), onClose()), onError: fail })
  }
  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title="Lưu thành mẫu bảng điểm"
      subtitle="Lưu tên đầu điểm, trọng số, cách tính và tên các cột điểm (không lưu điểm). Mẫu trùng tên sẽ được ghi đè."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" type="submit" form="save-grade-template" disabled={!name.trim() || save.isPending}>
            Lưu mẫu
          </Button>
        </>
      }
    >
      <form id="save-grade-template" onSubmit={submit}>
        <Field label="Tên mẫu" required>
          {(id) => (
            <Input id={id} value={name} maxLength={100} onChange={(e) => setName(e.target.value)} placeholder="VD: Lớp THCS 4 đầu điểm" />
          )}
        </Field>
      </form>
    </Modal>
  )
}

/** Lists the teacher's templates; applying one creates its components in the (empty) class. */
export function ApplyGradeTemplateModal({ classId, onClose }) {
  const templates = useGradeTemplates()
  const apply = useApplyGradeTemplate(classId)
  const remove = useDeleteGradeTemplate()
  return (
    <Modal
      open
      onClose={onClose}
      size="md"
      title="Dùng mẫu bảng điểm của tôi"
      subtitle="Tạo đầu điểm và cột điểm theo mẫu; không có điểm nào được chép."
    >
      <QueryState query={templates}>
        {(list) =>
          list.length === 0 ? (
            <EmptyState
              icon={LayoutTemplate}
              title="Chưa có mẫu nào"
              description='Mở bảng điểm của một lớp đã thiết lập, bấm "Lưu thành mẫu" để dùng lại cho lớp mới.'
            />
          ) : (
            <ul className="flex flex-col gap-2.5">
              {list.map((t) => (
                <li key={t.id} className="flex flex-col gap-3 rounded-2xl bg-[#f1f5f9] p-4 sm:flex-row sm:items-center sm:justify-between">
                  <div className="min-w-0">
                    <p className="font-semibold text-ink">{t.templateName}</p>
                    <p className="text-xs text-ink-muted">
                      {t.components.map((c) => `${c.componentName} ${score(c.weightPercent)}%`).join(' · ')}
                    </p>
                    <p className="text-xs text-ink-muted">
                      Tổng {score(t.totalWeightPercent)}% · cập nhật {date(t.updatedAt)}
                    </p>
                  </div>
                  <div className="flex shrink-0 gap-2">
                    <Button
                      variant="danger-ghost"
                      size="icon"
                      aria-label={`Xoá mẫu ${t.templateName}`}
                      onClick={() => window.confirm(`Xoá mẫu "${t.templateName}"?`) && remove.mutate(t.id, { onError: fail })}
                    >
                      <Trash2 className="size-4" strokeWidth={1.5} />
                    </Button>
                    <Button
                      variant="solid"
                      size="sm"
                      disabled={apply.isPending}
                      onClick={() =>
                        apply.mutate(t.id, { onSuccess: () => (toast.success('Đã tạo đầu điểm theo mẫu'), onClose()), onError: fail })
                      }
                    >
                      Dùng mẫu này
                    </Button>
                  </div>
                </li>
              ))}
            </ul>
          )
        }
      </QueryState>
    </Modal>
  )
}
