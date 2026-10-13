import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { KeyRound, Link2 } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import { StatusBadge } from '../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import { Field, Input } from '../../components/ui/Field.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useClaimProfile, useJoinClass, useMyJoinRequests } from '../../features/student/api.js'
import { errorMessage } from '../../lib/api.js'
import { JOIN_REQUEST_STATUS } from '../../lib/labels.js'
import { dateTime } from '../../lib/format.js'

function CodeForm({ label, hint, button, onSubmit, pending }) {
  const { register, handleSubmit, reset } = useForm({ defaultValues: { code: '' } })
  return (
    <form onSubmit={handleSubmit((v) => onSubmit(v.code, reset))} className="flex flex-col gap-3" noValidate>
      <Field label={label} hint={hint}>
        {(id) => (
          <Input
            id={id}
            autoCapitalize="characters"
            autoComplete="off"
            className="font-mono text-lg tracking-[0.2em] uppercase"
            {...register('code', { required: true })}
          />
        )}
      </Field>
      <Button type="submit" variant="solid" disabled={pending}>
        {button}
      </Button>
    </form>
  )
}

export default function StudentJoinPage() {
  const join = useJoinClass()
  const claim = useClaimProfile()
  const requests = useMyJoinRequests()

  return (
    <>
      <PageHeader icon={KeyRound} eyebrow="Cổng học viên"
        title="Vào lớp học" description="Nhập mã thầy cô gửi qua Zalo/tin nhắn." />
      <div className="grid grid-cols-1 gap-5 lg:grid-cols-2">
        <Reveal variant="app">
          <Card className="h-full">
            <CardHeader title="Mã lớp" icon={KeyRound} subtitle="Gửi yêu cầu, thầy cô duyệt rồi bạn vào lớp" />
            <CardBody>
              <CodeForm
                label="Mã lớp (6 ký tự)"
                button="Gửi yêu cầu vào lớp"
                pending={join.isPending}
                onSubmit={(code, reset) =>
                  join.mutate(code, {
                    onSuccess: (r) => (toast.success(`Đã gửi yêu cầu vào lớp ${r.className}`), reset()),
                    onError: (e) => toast.error(errorMessage(e)),
                  })
                }
              />
            </CardBody>
          </Card>
        </Reveal>
        <Reveal variant="app">
          <Card className="h-full">
            <CardHeader title="Mã nhận hồ sơ" icon={Link2} subtitle="Dùng khi thầy cô đã tạo sẵn hồ sơ và lịch sử học cho bạn" />
            <CardBody>
              <CodeForm
                label="Mã nhận hồ sơ (8 ký tự)"
                hint="Sau khi nhận, tên hiển thị là tên bạn đã đặt cho tài khoản."
                button="Nhận hồ sơ"
                pending={claim.isPending}
                onSubmit={(code, reset) =>
                  claim.mutate(code, {
                    onSuccess: () => (toast.success('Đã nhận hồ sơ, lịch sử học được giữ nguyên'), reset()),
                    onError: (e) => toast.error(errorMessage(e)),
                  })
                }
              />
            </CardBody>
          </Card>
        </Reveal>
      </div>
      <Reveal variant="app" className="mt-5">
        <Card>
          <CardHeader title="Yêu cầu đã gửi" />
          <QueryState query={requests}>
            {(list) =>
              list.length === 0 ? (
                <EmptyState title="Chưa gửi yêu cầu nào" />
              ) : (
                <ul className="divide-y divide-line">
                  {list.map((r) => (
                    <li key={r.id} className="flex flex-wrap items-center justify-between gap-2 px-5 py-3">
                      <div>
                        <p className="font-medium">{r.className}</p>
                        <p className="text-xs text-ink-muted">
                          {r.teacherName} · {dateTime(r.requestedAt)}
                          {r.rejectionReason ? ` · ${r.rejectionReason}` : ''}
                        </p>
                      </div>
                      <StatusBadge status={JOIN_REQUEST_STATUS[r.status]} />
                    </li>
                  ))}
                </ul>
              )
            }
          </QueryState>
        </Card>
      </Reveal>
    </>
  )
}
