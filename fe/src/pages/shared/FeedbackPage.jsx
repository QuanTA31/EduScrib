import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useLocation } from 'react-router'
import { useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { ImagePlus, Images, MessageSquare, X } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import { Field, Input, Select, Textarea } from '../../components/ui/Field.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useMyFeedback, useSubmitFeedback } from '../../features/common/api.js'
import { uploadFeedbackScreenshots } from '../../features/common/feedbackApi.js'
import { downloadFile } from '../../lib/download.js'
import { errorMessage } from '../../lib/api.js'
import { FEEDBACK_STATUS, FEEDBACK_TYPE } from '../../lib/labels.js'
import { dateTime } from '../../lib/format.js'

const MAX_SHOTS = 3
const MAX_BYTES = 5 * 1024 * 1024
const IMAGE_TYPES = ['image/png', 'image/jpeg', 'image/webp']

// Teachers and students report bugs / ideas / questions to the admin and read the replies
export default function FeedbackPage() {
  const mine = useMyFeedback()
  const submit = useSubmitFeedback()
  const queryClient = useQueryClient()
  const location = useLocation()
  const [shots, setShots] = useState([])
  const { register, handleSubmit, reset, formState } = useForm({ defaultValues: { feedbackType: 'BUG_REPORT', title: '', content: '' } })

  /** Adds picked or pasted images (PNG/JPG/WebP ≤ 5 MB), keeping at most three. */
  const addShots = (files) => {
    const valid = [...files].filter((f) => IMAGE_TYPES.includes(f.type))
    if (valid.some((f) => f.size > MAX_BYTES)) toast.error('Mỗi ảnh tối đa 5 MB')
    setShots((prev) => [...prev, ...valid.filter((f) => f.size <= MAX_BYTES)].slice(0, MAX_SHOTS))
  }

  const onSubmit = (v) =>
    submit.mutate(
      { ...v, pageUrl: location.state?.from ?? null },
      {
        onSuccess: async (created) => {
          try {
            if (shots.length) await uploadFeedbackScreenshots(created.id, shots)
            toast.success('Cảm ơn bạn! Góp ý đã được gửi tới quản trị viên.')
          } catch (e) {
            toast.error(`Đã gửi góp ý nhưng chưa tải được ảnh: ${errorMessage(e)}`)
          }
          reset()
          setShots([])
          queryClient.invalidateQueries({ queryKey: ['feedback'] })
        },
        onError: (e) => toast.error(errorMessage(e)),
      },
    )

  return (
    <>
      <PageHeader
        icon={MessageSquare}
        eyebrow="Hỗ trợ"
        title="Trung tâm góp ý & phản hồi"
        description="Gửi lỗi, ý tưởng hoặc câu hỏi. Quản trị viên sẽ trả lời tại đây."
      />
      <div className="grid grid-cols-1 gap-5 xl:grid-cols-5">
        <Reveal variant="app" className="xl:col-span-2">
          <Card>
            <CardHeader title="Gửi góp ý mới" />
            <CardBody>
              <form
                onSubmit={handleSubmit(onSubmit)}
                onPaste={(e) => {
                  const images = [...e.clipboardData.files].filter((f) => f.type.startsWith('image/'))
                  if (images.length) (e.preventDefault(), addShots(images))
                }}
                className="flex flex-col gap-4"
                noValidate
              >
                <Field label="Loại">
                  {(id) => (
                    <Select id={id} {...register('feedbackType')}>
                      {Object.entries(FEEDBACK_TYPE).map(([value, label]) => (
                        <option key={value} value={value}>
                          {label}
                        </option>
                      ))}
                    </Select>
                  )}
                </Field>
                <Field label="Tiêu đề" required error={formState.errors.title && 'Nhập tiêu đề'}>
                  {(id) => <Input id={id} {...register('title', { required: true })} />}
                </Field>
                <Field
                  label="Nội dung"
                  required
                  hint="Không nhập mật khẩu hay thông tin nhạy cảm"
                  error={formState.errors.content && 'Nhập nội dung'}
                >
                  {(id) => <Textarea id={id} rows={5} {...register('content', { required: true })} />}
                </Field>
                <div className="flex flex-col gap-2">
                  <span className="text-sm font-semibold text-ink">Ảnh chụp màn hình (tuỳ chọn)</span>
                  <div className="flex flex-wrap gap-2">
                    {shots.map((file, index) => (
                      <span
                        key={`${file.name}-${index}`}
                        className="inline-flex items-center gap-1 rounded-full bg-[#f1f5f9] py-1 pr-1 pl-3 text-xs"
                      >
                        <span className="max-w-40 truncate">{file.name || `Ảnh ${index + 1}`}</span>
                        <button
                          type="button"
                          onClick={() => setShots((prev) => prev.filter((_, i) => i !== index))}
                          className="inline-flex size-8 items-center justify-center rounded-full text-ink-muted hover:bg-paper hover:text-danger"
                          aria-label={`Bỏ ảnh ${index + 1}`}
                        >
                          <X className="size-3.5" strokeWidth={2} />
                        </button>
                      </span>
                    ))}
                    {shots.length < MAX_SHOTS && (
                      <label className="inline-flex min-h-11 cursor-pointer items-center gap-1.5 rounded-full border border-dashed border-line px-4 text-sm font-semibold text-primary hover:bg-primary-soft">
                        <ImagePlus className="size-4" strokeWidth={1.75} /> Thêm ảnh
                        <input
                          type="file"
                          accept="image/png,image/jpeg,image/webp"
                          multiple
                          className="sr-only"
                          onChange={(e) => (addShots(e.target.files), (e.target.value = ''))}
                        />
                      </label>
                    )}
                  </div>
                  <p className="text-xs text-ink-muted">
                    Tối đa 3 ảnh PNG/JPG/WebP, mỗi ảnh ≤ 5 MB. Có thể dán ảnh (Ctrl+V) vào ô nội dung.
                  </p>
                </div>
                <Button type="submit" variant="solid" disabled={submit.isPending}>
                  Gửi góp ý
                </Button>
              </form>
            </CardBody>
          </Card>
        </Reveal>
        <Reveal variant="app" className="xl:col-span-3">
          <Card>
            <CardHeader title="Góp ý của bạn" />
            <QueryState query={mine}>
              {(list) =>
                list.length === 0 ? (
                  <EmptyState title="Bạn chưa gửi góp ý nào" />
                ) : (
                  <ul className="divide-y divide-line">
                    {list.map((f) => (
                      <li key={f.id} className="px-5 py-4">
                        <div className="flex flex-wrap items-center gap-2">
                          <p className="font-medium">{f.title}</p>
                          <Badge>{FEEDBACK_TYPE[f.feedbackType]}</Badge>
                          <StatusBadge status={FEEDBACK_STATUS[f.status]} />
                        </div>
                        <p className="mt-1 text-sm text-ink-muted">{f.content}</p>
                        <p className="mt-1 flex flex-wrap items-center gap-2 text-xs text-ink-muted">
                          {dateTime(f.createdAt)}
                          {f.screenshotIds?.map((fileId, i) => (
                            <button
                              key={fileId}
                              type="button"
                              onClick={() =>
                                downloadFile(`/feedback/${f.id}/screenshots/${fileId}`, { open: true }).catch((e) => toast.error(e.message))
                              }
                              className="inline-flex min-h-8 items-center gap-1 rounded-full bg-[#f1f5f9] px-2.5 font-semibold text-primary hover:bg-primary-soft"
                            >
                              <Images className="size-3.5" strokeWidth={1.75} /> Ảnh {i + 1}
                            </button>
                          ))}
                        </p>
                        {f.replies.map((r) => (
                          <div key={r.id} className="mt-3 rounded-md border-l-4 border-primary bg-primary-soft/60 px-3 py-2 text-sm">
                            <p className="text-xs font-semibold text-primary">
                              {r.fromAdmin ? 'Quản trị viên' : 'Bạn'} · {dateTime(r.createdAt)}
                            </p>
                            <p className="mt-0.5">{r.content}</p>
                          </div>
                        ))}
                      </li>
                    ))}
                  </ul>
                )
              }
            </QueryState>
          </Card>
        </Reveal>
      </div>
    </>
  )
}
