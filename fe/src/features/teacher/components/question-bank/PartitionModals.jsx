import { useState } from 'react'
import { toast } from 'sonner'
import Modal from '../../../../components/ui/Modal.jsx'
import Button from '../../../../components/ui/Button.jsx'
import { Field, Input, Select } from '../../../../components/ui/Field.jsx'
import { useDeletePartition, useSavePartition, useSubjectOptions } from '../../api.js'
import { errorMessage } from '../../../../lib/api.js'
import { PartitionOptions } from './PartitionTree.jsx'

const MAX_DEPTH = 5

/** Ids of the partition and everything below it (they cannot become its parent). */
const subtreeIds = (partitions, id) => {
  const ids = [id]
  partitions.forEach((p) => p.parentId != null && ids.includes(p.parentId) && ids.push(p.id))
  return ids
}

/** Create a partition (optionally under a parent) or rename / move / change the subject of one. */
function PartitionForm({ partition, parentId, partitions, onClose, onSaved }) {
  const save = useSavePartition()
  const subjects = useSubjectOptions()
  const [name, setName] = useState(partition?.name ?? '')
  const [parent, setParent] = useState(String(partition ? (partition.parentId ?? '') : (parentId ?? '')))
  const [subjectId, setSubjectId] = useState(String(partition?.subjectId ?? ''))
  const exclude = partition ? subtreeIds(partitions, partition.id) : []
  const parents = partitions.filter((p) => p.depth < MAX_DEPTH)
  const inherited = parent ? partitions.find((p) => p.id === Number(parent))?.subjectName : null

  const submit = (e) => {
    e.preventDefault()
    if (!name.trim()) return
    save.mutate(
      { id: partition?.id, name: name.trim(), parentId: parent ? Number(parent) : null, subjectId: subjectId ? Number(subjectId) : null },
      {
        onSuccess: (saved) => {
          toast.success(partition ? 'Đã lưu phân vùng' : 'Đã tạo phân vùng')
          onSaved?.(saved)
          onClose()
        },
        onError: (err) => toast.error(errorMessage(err)),
      },
    )
  }

  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title={partition ? 'Sửa phân vùng' : 'Phân vùng mới'}
      subtitle="Phân vùng giống thư mục: chia ngân hàng theo môn, chương, dạng bài… (tối đa 5 cấp)."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={submit} disabled={save.isPending || !name.trim()}>
            {partition ? 'Lưu' : 'Tạo phân vùng'}
          </Button>
        </>
      }
    >
      <form className="flex flex-col gap-4" onSubmit={submit}>
        <Field label="Tên phân vùng" required>
          {(id) => (
            <Input id={id} autoFocus maxLength={150} value={name} placeholder="VD: Chương 2 – Phân số" onChange={(e) => setName(e.target.value)} />
          )}
        </Field>
        <Field label="Nằm trong" hint="Để trống = phân vùng cấp 1">
          {(id) => (
            <Select id={id} value={parent} onChange={(e) => setParent(e.target.value)}>
              <option value="">— Cấp 1 (không có phân vùng cha) —</option>
              <PartitionOptions partitions={parents} exclude={exclude} />
            </Select>
          )}
        </Field>
        <Field label="Môn" hint={inherited ? `Để trống = dùng môn của phân vùng cha (${inherited})` : 'Không bắt buộc'}>
          {(id) => (
            <Select id={id} value={subjectId} onChange={(e) => setSubjectId(e.target.value)}>
              <option value="">— Không chọn —</option>
              {subjects.data?.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </Select>
          )}
        </Field>
      </form>
    </Modal>
  )
}

export function PartitionModal({ open, ...props }) {
  if (!open) return null
  return <PartitionForm key={props.partition?.id ?? `new-${props.parentId ?? ''}`} {...props} />
}

/** Delete an empty-of-children partition; its questions move to another partition or become "not filed". */
function DeleteForm({ partition, partitions, onClose, onDeleted }) {
  const remove = useDeletePartition()
  const [target, setTarget] = useState('')
  const hasChildren = partitions.some((p) => p.parentId === partition.id)
  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title={`Xoá phân vùng "${partition.name}"?`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button
            variant="danger"
            disabled={hasChildren || remove.isPending}
            onClick={() =>
              remove.mutate(
                { id: partition.id, moveQuestionsTo: target ? Number(target) : undefined },
                {
                  onSuccess: () => (toast.success('Đã xoá phân vùng'), onDeleted?.(), onClose()),
                  onError: (err) => toast.error(errorMessage(err)),
                },
              )
            }
          >
            Xoá phân vùng
          </Button>
        </>
      }
    >
      {hasChildren ? (
        <p className="text-sm text-ink-muted">Phân vùng này còn phân vùng con. Hãy xoá hoặc chuyển các phân vùng con trước.</p>
      ) : (
        <div className="flex flex-col gap-3 text-sm">
          <p className="text-ink-muted">
            {partition.questionCount
              ? `${partition.questionCount} câu hỏi trong phân vùng sẽ được chuyển sang:`
              : 'Phân vùng không có câu hỏi nào.'}
          </p>
          {partition.questionCount > 0 && (
            <Field label="Chuyển câu hỏi tới">
              {(id) => (
                <Select id={id} value={target} onChange={(e) => setTarget(e.target.value)}>
                  <option value="">Chưa phân vùng</option>
                  <PartitionOptions partitions={partitions} exclude={[partition.id]} />
                </Select>
              )}
            </Field>
          )}
          <p className="text-xs text-ink-muted">Bài thi đã tạo vẫn giữ nguyên câu hỏi.</p>
        </div>
      )}
    </Modal>
  )
}

export function DeletePartitionModal({ partition, ...props }) {
  if (!partition) return null
  return <DeleteForm key={partition.id} partition={partition} {...props} />
}
