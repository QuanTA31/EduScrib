import { useState } from 'react'
import { toast } from 'sonner'
import { Download, Plus, Sparkles, Trash2 } from 'lucide-react'
import Modal from '../../../../components/ui/Modal.jsx'
import Chip from '../../../../components/ui/Chip.jsx'
import Button from '../../../../components/ui/Button.jsx'
import Tabs from '../../../../components/ui/Tabs.jsx'
import { Field, Input, Select, Textarea } from '../../../../components/ui/Field.jsx'
import { SkeletonRows } from '../../../../components/ui/Feedback.jsx'
import {
  useClasses,
  useCreateTag,
  useDeleteMaterial,
  useFolders,
  useMaterial,
  useMaterialTags,
  useShareMaterial,
  useStudents,
  useSubjectOptions,
  useSuggestTags,
  useUpdateMaterial,
} from '../../api.js'
import { errorMessage } from '../../../../lib/api.js'
import { downloadFile, isPreviewable } from '../../../../lib/download.js'
import { dateTime, fileSize } from '../../../../lib/format.js'
import { CLASS_STATUS } from '../../../../lib/labels.js'

const fail = (e) => toast.error(errorMessage(e))

function InfoForm({ detail, onClose }) {
  const m = detail.material
  const folders = useFolders()
  const subjects = useSubjectOptions()
  const tags = useMaterialTags()
  const createTag = useCreateTag()
  const suggest = useSuggestTags()
  const update = useUpdateMaterial()
  const remove = useDeleteMaterial()
  const [form, setForm] = useState({
    title: m.title,
    description: m.description ?? '',
    folderId: m.folderId ?? '',
    subjectId: m.subjectId ?? '',
    tagIds: m.tags.map((t) => t.id),
    extractedText: detail.extractedText ?? '',
  })
  const [newTag, setNewTag] = useState('')
  const [suggestions, setSuggestions] = useState([])
  const set = (key, value) => setForm((f) => ({ ...f, [key]: value }))

  const addTagByName = (name) =>
    createTag.mutate(name, {
      onSuccess: (tag) => {
        set('tagIds', form.tagIds.includes(tag.id) ? form.tagIds : [...form.tagIds, tag.id])
        setSuggestions((s) => s.filter((x) => x !== name))
        setNewTag('')
      },
      onError: fail,
    })

  const save = () =>
    update.mutate(
      {
        id: m.id,
        title: form.title,
        description: form.description || null,
        folderId: form.folderId ? Number(form.folderId) : null,
        subjectId: form.subjectId ? Number(form.subjectId) : null,
        tagIds: form.tagIds,
        extractedText: form.extractedText || null,
      },
      { onSuccess: () => toast.success('Đã lưu tài liệu'), onError: fail },
    )

  return (
    <div className="flex flex-col gap-4">
      <Field label="Tên tài liệu" required>
        {(id) => <Input id={id} value={form.title} maxLength={200} onChange={(e) => set('title', e.target.value)} />}
      </Field>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <Field label="Thư mục">
          {(id) => (
            <Select id={id} value={form.folderId} onChange={(e) => set('folderId', e.target.value)}>
              <option value="">— Thư mục gốc —</option>
              {folders.data?.map((f) => (
                <option key={f.id} value={f.id}>
                  {f.folderName}
                </option>
              ))}
            </Select>
          )}
        </Field>
        <Field label="Môn">
          {(id) => (
            <Select id={id} value={form.subjectId} onChange={(e) => set('subjectId', e.target.value)}>
              <option value="">— Không chọn —</option>
              {subjects.data?.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </Select>
          )}
        </Field>
      </div>
      <Field label="Mô tả">
        {(id) => <Textarea id={id} rows={2} value={form.description} onChange={(e) => set('description', e.target.value)} />}
      </Field>
      <fieldset className="flex flex-col gap-2">
        <legend className="mb-1 text-sm font-medium">Tag</legend>
        <div className="flex flex-wrap gap-2">
          {tags.data?.map((t) => (
            <Chip
              key={t.id}
              active={form.tagIds.includes(t.id)}
              onClick={() => set('tagIds', form.tagIds.includes(t.id) ? form.tagIds.filter((x) => x !== t.id) : [...form.tagIds, t.id])}
            >
              {t.tagName}
            </Chip>
          ))}
        </div>
        <div className="flex flex-col gap-2 sm:flex-row">
          <Input value={newTag} maxLength={50} placeholder="Tag mới" aria-label="Tag mới" onChange={(e) => setNewTag(e.target.value)} />
          <Button variant="secondary" size="sm" disabled={!newTag.trim()} onClick={() => addTagByName(newTag.trim())}>
            <Plus className="size-4" strokeWidth={1.5} /> Thêm
          </Button>
          <Button
            variant="ghost"
            size="sm"
            disabled={suggest.isPending}
            onClick={() =>
              suggest.mutate(
                { title: form.title, text: `${form.description} ${form.extractedText}` },
                { onSuccess: (list) => (list.length ? setSuggestions(list) : toast('Không tìm thấy gợi ý phù hợp')), onError: fail },
              )
            }
          >
            <Sparkles className="size-4" strokeWidth={1.5} /> Gợi ý tag
          </Button>
        </div>
        {suggestions.length > 0 && (
          <div className="flex flex-wrap items-center gap-2 rounded-md bg-app/70 p-2 text-sm">
            <span className="text-xs text-ink-muted">Gợi ý theo từ khoá:</span>
            {suggestions.map((s) => (
              <Chip key={s} onClick={() => addTagByName(s)}>
                + {s}
              </Chip>
            ))}
          </div>
        )}
      </fieldset>
      <Field label="Chữ trong tài liệu (để tìm kiếm)" hint="Tự điền khi quét tài liệu; có thể dán nội dung vào đây">
        {(id) => <Textarea id={id} rows={4} value={form.extractedText} onChange={(e) => set('extractedText', e.target.value)} />}
      </Field>
      <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-between">
        <Button
          variant="danger-ghost"
          size="sm"
          onClick={() =>
            window.confirm(`Xoá "${m.title}"? Học viên được chia sẻ cũng không xem được nữa.`) &&
            remove.mutate(m.id, { onSuccess: onClose, onError: fail })
          }
        >
          <Trash2 className="size-4" strokeWidth={1.5} /> Xoá tài liệu
        </Button>
        <Button variant="solid" size="sm" onClick={save} disabled={update.isPending || !form.title.trim()}>
          Lưu thay đổi
        </Button>
      </div>
    </div>
  )
}

function ShareForm({ detail }) {
  const m = detail.material
  const classes = useClasses()
  const students = useStudents()
  const share = useShareMaterial()
  const [classIds, setClassIds] = useState(m.sharedClasses.map((c) => c.id))
  const [studentIds, setStudentIds] = useState(m.sharedStudents.map((s) => s.id))
  const toggle = (list, setList, id) => setList(list.includes(id) ? list.filter((x) => x !== id) : [...list, id])
  // Only open classes can receive new shares; inactive classes already shared stay listed so they can be unshared
  const shareableClasses = classes.data?.filter(
    (c) => c.classStatus === 'ACTIVE' || m.sharedClasses.some((s) => s.id === c.id),
  )
  return (
    <div className="flex flex-col gap-4">
      <p className="text-sm text-ink-muted">Học viên có tài khoản thấy tài liệu ở mục “Tài liệu” và nhận thông báo khi được chia sẻ mới.</p>
      <fieldset>
        <legend className="mb-2 text-sm font-medium">Cả lớp</legend>
        <div className="flex flex-wrap gap-2">
          {shareableClasses?.map((c) => (
            <Chip key={c.id} active={classIds.includes(c.id)} onClick={() => toggle(classIds, setClassIds, c.id)}>
              {c.className}
              {c.classStatus !== 'ACTIVE' && ` · ${CLASS_STATUS[c.classStatus]?.label ?? c.classStatus}`}
            </Chip>
          ))}
          {shareableClasses?.length === 0 && <p className="text-sm text-ink-muted">Chưa có lớp đang mở.</p>}
        </div>
      </fieldset>
      <fieldset>
        <legend className="mb-2 text-sm font-medium">Từng học viên</legend>
        <div className="flex max-h-48 flex-wrap gap-2 overflow-y-auto">
          {students.data
            ?.filter((s) => s.hasAccount)
            .map((s) => (
              <Chip key={s.id} active={studentIds.includes(s.id)} onClick={() => toggle(studentIds, setStudentIds, s.id)}>
                {s.displayName}
              </Chip>
            ))}
        </div>
      </fieldset>
      <Button
        variant="solid"
        size="sm"
        className="self-end"
        disabled={share.isPending}
        onClick={() =>
          share.mutate({ id: m.id, classIds, studentIds }, { onSuccess: () => toast.success('Đã cập nhật chia sẻ'), onError: fail })
        }
      >
        Lưu chia sẻ
      </Button>
    </div>
  )
}

function MaterialDialog({ materialId, onClose }) {
  const detail = useMaterial(materialId)
  const [tab, setTab] = useState('info')
  const m = detail.data?.material
  return (
    <Modal
      open
      onClose={onClose}
      size="lg"
      title={m?.title ?? 'Tài liệu'}
      subtitle={m ? `${m.fileName} · ${fileSize(m.sizeBytes)} · ${dateTime(m.createdAt)}` : undefined}
      footer={
        m && (
          <Button
            variant="secondary"
            onClick={() =>
              downloadFile(`/teacher/materials/${m.id}/file`, {
                open: isPreviewable(m.contentType),
                fallbackName: m.fileName,
              }).catch((e) => toast.error(e.message))
            }
          >
            <Download className="size-4" strokeWidth={1.5} /> Mở / tải tệp
          </Button>
        )
      }
    >
      {!detail.data ? (
        <SkeletonRows />
      ) : (
        <div className="flex flex-col gap-4">
          <Tabs
            tabs={[
              { value: 'info', label: 'Thông tin' },
              { value: 'share', label: 'Chia sẻ', count: m.sharedClasses.length + m.sharedStudents.length || null },
            ]}
            value={tab}
            onChange={setTab}
          />
          {tab === 'info' ? <InfoForm detail={detail.data} onClose={onClose} /> : <ShareForm detail={detail.data} />}
        </div>
      )}
    </Modal>
  )
}

export default function MaterialModal({ materialId, onClose }) {
  if (!materialId) return null
  return <MaterialDialog key={materialId} materialId={materialId} onClose={onClose} />
}
