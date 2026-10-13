import { useRef, useState } from 'react'
import { toast } from 'sonner'
import { Award, ImagePlus, Pencil, Plus, Trash2 } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import Modal from '../../../components/ui/Modal.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Field, Input, Textarea } from '../../../components/ui/Field.jsx'
import { EmptyState, QueryState, Skeleton } from '../../../components/ui/Feedback.jsx'
import {
  useDeleteExperience,
  useDeleteProfileImage,
  useExperiences,
  useProfileImage,
  useSaveExperience,
  useUploadProfileImage,
} from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { initials } from '../../../lib/format.js'

const MAX_IMAGE = 5 * 1024 * 1024

/** Avatar (square) or cover (wide) of the public page: preview, upload (≤ 5 MB), remove. */
function ImageSlot({ kind, label, has, name }) {
  // Bump after each change so the cached object URL is refetched
  const [version, setVersion] = useState(0)
  const image = useProfileImage(kind, has, version)
  const upload = useUploadProfileImage()
  const remove = useDeleteProfileImage()
  const input = useRef(null)
  const pick = (file) => {
    if (!file) return
    if (!file.type.startsWith('image/')) return toast.error('Chỉ nhận tệp ảnh (JPG, PNG, WebP)')
    if (file.size > MAX_IMAGE) return toast.error('Ảnh tối đa 5 MB')
    upload.mutate(
      { kind, file },
      {
        onSuccess: () => (setVersion((v) => v + 1), toast.success(`Đã cập nhật ${label.toLowerCase()}`)),
        onError: (e) => toast.error(errorMessage(e)),
      },
    )
  }
  const cover = kind === 'cover'
  return (
    <div className="flex flex-col gap-2">
      <p className="text-sm font-semibold text-ink">{label}</p>
      <div
        className={`relative flex items-center justify-center overflow-hidden bg-gradient-to-br from-primary via-[#5b4ef0] to-night text-white ${
          cover ? 'aspect-[3/1] w-full rounded-2xl' : 'size-28 rounded-3xl text-3xl font-extrabold'
        }`}
      >
        {has && image.isPending ? (
          <Skeleton className="absolute inset-0" />
        ) : has && image.data ? (
          <img src={image.data} alt={label} className="absolute inset-0 size-full object-cover" />
        ) : cover ? (
          <span className="text-sm font-semibold text-white/80">Chưa có ảnh bìa</span>
        ) : (
          initials(name)
        )}
      </div>
      <div className="flex flex-wrap gap-2">
        <Button variant="secondary" size="xs" onClick={() => input.current?.click()} disabled={upload.isPending}>
          <ImagePlus className="size-3.5" strokeWidth={1.75} /> {has ? 'Đổi ảnh' : 'Tải ảnh lên'}
        </Button>
        {has && (
          <Button
            variant="danger-ghost"
            size="xs"
            disabled={remove.isPending}
            onClick={() =>
              window.confirm(`Xoá ${label.toLowerCase()}?`) &&
              remove.mutate(kind, { onSuccess: () => setVersion((v) => v + 1), onError: (e) => toast.error(errorMessage(e)) })
            }
          >
            <Trash2 className="size-3.5" strokeWidth={1.75} /> Xoá
          </Button>
        )}
        <input
          ref={input}
          type="file"
          accept="image/jpeg,image/png,image/webp"
          className="sr-only"
          onChange={(e) => (pick(e.target.files[0]), (e.target.value = ''))}
        />
      </div>
    </div>
  )
}

export function ProfileImagesCard({ profile }) {
  return (
    <Card>
      <CardHeader icon={ImagePlus} title="Ảnh đại diện & ảnh bìa" subtitle="Hiện trên trang giới thiệu công khai. Ảnh tối đa 5 MB." />
      <CardBody className="grid grid-cols-1 gap-5 sm:grid-cols-[auto_1fr]">
        <ImageSlot kind="avatar" label="Ảnh đại diện" has={profile.hasAvatar} name={profile.fullName} />
        <ImageSlot kind="cover" label="Ảnh bìa" has={profile.hasCover} name={profile.fullName} />
      </CardBody>
    </Card>
  )
}

const EMPTY_EXPERIENCE = { title: '', organization: '', startYear: '', endYear: '', description: '' }

function ExperienceModal({ experience, onClose }) {
  const save = useSaveExperience()
  const [form, setForm] = useState(() =>
    experience
      ? {
          title: experience.title,
          organization: experience.organization ?? '',
          startYear: experience.startYear ?? '',
          endYear: experience.endYear ?? '',
          description: experience.description ?? '',
        }
      : EMPTY_EXPERIENCE,
  )
  const set = (key) => (e) => setForm((f) => ({ ...f, [key]: e.target.value }))
  const year = (v) => (v === '' ? null : Number(v))
  const submit = () =>
    save.mutate(
      {
        id: experience?.id,
        title: form.title.trim(),
        organization: form.organization.trim() || null,
        startYear: year(form.startYear),
        endYear: year(form.endYear),
        description: form.description.trim() || null,
        displayOrder: experience?.displayOrder ?? null,
      },
      { onSuccess: () => (toast.success('Đã lưu'), onClose()), onError: (e) => toast.error(errorMessage(e)) },
    )
  return (
    <Modal
      open
      onClose={onClose}
      size="md"
      title={experience ? 'Sửa bằng cấp / kinh nghiệm' : 'Thêm bằng cấp / kinh nghiệm'}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={submit} disabled={!form.title.trim() || save.isPending}>
            Lưu
          </Button>
        </>
      }
    >
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <Field label="Tên bằng cấp / vị trí" required className="sm:col-span-2">
          {(id) => (
            <Input id={id} maxLength={200} placeholder="VD: Thạc sĩ Lý luận & PPDH Toán" value={form.title} onChange={set('title')} />
          )}
        </Field>
        <Field label="Nơi cấp / nơi làm việc" className="sm:col-span-2">
          {(id) => <Input id={id} maxLength={200} value={form.organization} onChange={set('organization')} />}
        </Field>
        <Field label="Từ năm">
          {(id) => (
            <Input id={id} type="number" min="1950" max="2100" inputMode="numeric" value={form.startYear} onChange={set('startYear')} />
          )}
        </Field>
        <Field label="Đến năm" hint="Để trống = đến nay">
          {(id) => <Input id={id} type="number" min="1950" max="2100" inputMode="numeric" value={form.endYear} onChange={set('endYear')} />}
        </Field>
        <Field label="Mô tả" className="sm:col-span-2">
          {(id) => <Textarea id={id} rows={2} maxLength={2000} value={form.description} onChange={set('description')} />}
        </Field>
      </div>
    </Modal>
  )
}

export function ExperiencesCard() {
  const experiences = useExperiences()
  const remove = useDeleteExperience()
  const [editing, setEditing] = useState(null) // experience | 'new'
  return (
    <Card>
      <CardHeader
        icon={Award}
        title="Bằng cấp & kinh nghiệm"
        subtitle="Hiện ở mục “Bằng cấp & kinh nghiệm giảng dạy” trên trang công khai"
        actions={
          <Button variant="secondary" size="sm" onClick={() => setEditing('new')}>
            <Plus className="size-4" strokeWidth={1.75} /> Thêm
          </Button>
        }
      />
      <QueryState query={experiences}>
        {(list) =>
          list.length === 0 ? (
            <EmptyState
              icon={Award}
              title="Chưa có bằng cấp / kinh nghiệm"
              description="Thêm bằng cấp, chứng chỉ hoặc nơi từng giảng dạy."
            />
          ) : (
            <ul className="flex flex-col gap-2 px-4 pb-4 md:px-5">
              {list.map((e) => (
                <li key={e.id} className="flex items-start justify-between gap-3 rounded-2xl bg-[#f1f5f9] p-3.5">
                  <div className="min-w-0 text-sm">
                    <p className="font-bold">{e.title}</p>
                    <p className="text-xs text-ink-muted">
                      {[
                        e.organization,
                        (e.startYear || e.endYear) && `${e.startYear ?? ''}${e.startYear ? ' – ' : ''}${e.endYear ?? 'nay'}`,
                      ]
                        .filter(Boolean)
                        .join(' · ')}
                    </p>
                  </div>
                  <span className="flex shrink-0">
                    <Button variant="ghost" size="icon" aria-label={`Sửa ${e.title}`} onClick={() => setEditing(e)}>
                      <Pencil className="size-4" strokeWidth={1.5} />
                    </Button>
                    <Button
                      variant="danger-ghost"
                      size="icon"
                      aria-label={`Xoá ${e.title}`}
                      onClick={() =>
                        window.confirm(`Xoá "${e.title}"?`) && remove.mutate(e.id, { onError: (err) => toast.error(errorMessage(err)) })
                      }
                    >
                      <Trash2 className="size-4" strokeWidth={1.5} />
                    </Button>
                  </span>
                </li>
              ))}
            </ul>
          )
        }
      </QueryState>
      {editing && <ExperienceModal experience={editing === 'new' ? null : editing} onClose={() => setEditing(null)} />}
    </Card>
  )
}
