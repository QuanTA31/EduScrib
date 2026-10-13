import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { HardDrive, Plus } from 'lucide-react'
import Badge from '../../../components/ui/Badge.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Card, CardHeader } from '../../../components/ui/Card.jsx'
import DataTable from '../../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { Checkbox, Field, Input } from '../../../components/ui/Field.jsx'
import Modal from '../../../components/ui/Modal.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import { useAdminStorageAddons, useCreateStorageAddon, useUpdateStorageAddon } from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { fileSize, money } from '../../../lib/format.js'

const GIB = 1024 * 1024 * 1024

/** Create / edit form of a storage add-on (size entered in GB, saved in bytes; the code is fixed once created). */
function AddonModal({ addon, onClose }) {
  const isNew = addon === 'new'
  const create = useCreateStorageAddon()
  const update = useUpdateStorageAddon()
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm({
    defaultValues: isNew
      ? { addonCode: '', addonName: '', extraGb: '', monthlyPrice: '', yearlyPrice: '', displayOrder: 0, active: true }
      : {
          addonName: addon.addonName,
          extraGb: Math.round((addon.extraBytes / GIB) * 100) / 100,
          monthlyPrice: addon.monthlyPrice,
          yearlyPrice: addon.yearlyPrice,
          displayOrder: addon.displayOrder,
          active: addon.active,
        },
  })
  const pending = create.isPending || update.isPending
  const onSubmit = (v) => {
    const body = {
      addonName: v.addonName.trim(),
      extraBytes: Math.round(Number(v.extraGb) * GIB),
      monthlyPrice: Number(v.monthlyPrice),
      yearlyPrice: Number(v.yearlyPrice),
      displayOrder: v.displayOrder === '' ? null : Number(v.displayOrder),
      active: v.active,
    }
    const done = { onSuccess: () => (toast.success('Đã lưu gói dung lượng'), onClose()), onError: (e) => toast.error(errorMessage(e)) }
    if (isNew) create.mutate({ ...body, addonCode: v.addonCode.trim().toUpperCase() }, done)
    else update.mutate({ id: addon.id, ...body }, done)
  }
  const positive = { required: 'Bắt buộc', min: { value: 1, message: 'Phải lớn hơn 0' } }
  return (
    <Modal
      open
      onClose={onClose}
      title={isNew ? 'Thêm gói dung lượng' : `Sửa ${addon.addonName}`}
      subtitle="Giá mới chỉ áp dụng cho yêu cầu mua/gia hạn tạo sau khi lưu."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)} disabled={pending}>
            Lưu
          </Button>
        </>
      }
    >
      <form className="grid grid-cols-1 gap-4 md:grid-cols-2" onSubmit={handleSubmit(onSubmit)}>
        {isNew && (
          <Field label="Mã" hint="Chữ in hoa, số, gạch dưới — không đổi được sau khi tạo" error={errors.addonCode?.message} required>
            {(id) => (
              <Input
                id={id}
                placeholder="PLUS_5GB"
                {...register('addonCode', {
                  required: 'Nhập mã gói dung lượng',
                  pattern: { value: /^[A-Za-z0-9_]{2,30}$/, message: 'Mã chỉ gồm chữ, số, gạch dưới (2–30 ký tự)' },
                })}
              />
            )}
          </Field>
        )}
        <Field label="Tên hiển thị" error={errors.addonName?.message} required>
          {(id) => <Input id={id} placeholder="Thêm 5 GB" {...register('addonName', { required: 'Nhập tên gói dung lượng' })} />}
        </Field>
        <Field label="Dung lượng thêm (GB)" error={errors.extraGb?.message} required>
          {(id) => (
            <Input
              id={id}
              type="number"
              step="0.5"
              min="0.5"
              {...register('extraGb', { required: 'Bắt buộc', min: { value: 0.01, message: 'Phải lớn hơn 0' } })}
            />
          )}
        </Field>
        <Field label="Giá tháng (đ)" error={errors.monthlyPrice?.message} required>
          {(id) => <Input id={id} type="number" min="1" {...register('monthlyPrice', positive)} />}
        </Field>
        <Field label="Giá năm (đ)" error={errors.yearlyPrice?.message} required>
          {(id) => <Input id={id} type="number" min="1" {...register('yearlyPrice', positive)} />}
        </Field>
        <Field label="Thứ tự hiển thị">{(id) => <Input id={id} type="number" {...register('displayOrder')} />}</Field>
        <Checkbox
          className="md:col-span-2"
          label="Đang bán"
          description="Tắt để ngừng bán gói mới; giáo viên đang dùng vẫn gia hạn được."
          {...register('active')}
        />
      </form>
    </Modal>
  )
}

/** "Gói dung lượng mua thêm" section of /admin/plans: catalog table + create/edit modal. */
export default function StorageAddonsSection() {
  const addons = useAdminStorageAddons()
  const [editing, setEditing] = useState(null)
  const addButton = (
    <Button variant="solid" size="sm" onClick={() => setEditing('new')}>
      <Plus className="size-4" strokeWidth={2} /> Thêm gói dung lượng
    </Button>
  )
  return (
    <Reveal variant="app" className="mt-5">
      <Card>
        <CardHeader
          icon={HardDrive}
          title="Gói dung lượng mua thêm"
          subtitle="Giáo viên mua kèm bất kỳ gói nào; gia hạn cùng kỳ gói trả phí."
          actions={addButton}
        />
        <QueryState query={addons}>
          {(list) => (
            <DataTable
              rows={list}
              mobileTitle={(a) => `${a.addonName} · +${fileSize(a.extraBytes)}`}
              empty={
                <EmptyState
                  icon={HardDrive}
                  title="Chưa có gói dung lượng"
                  description="Tạo gói (vd. +5, +10, +25, +50 GB) để giáo viên mua thêm dung lượng lưu trữ."
                  action={addButton}
                />
              }
              columns={[
                { key: 'addonName', header: 'Tên', hideOnMobile: true },
                { key: 'addonCode', header: 'Mã', render: (a) => <span className="font-mono text-xs">{a.addonCode}</span> },
                { key: 'extraBytes', header: 'Dung lượng', hideOnMobile: true, render: (a) => `+${fileSize(a.extraBytes)}` },
                { key: 'monthlyPrice', header: 'Giá tháng', className: 'text-right', render: (a) => money(a.monthlyPrice) },
                { key: 'yearlyPrice', header: 'Giá năm', className: 'text-right', render: (a) => money(a.yearlyPrice) },
                {
                  key: 'pricePerGb',
                  header: 'Giá/GB',
                  className: 'text-right',
                  render: (a) => money(Math.round(a.monthlyPrice / (a.extraBytes / GIB))),
                },
                { key: 'holders', header: 'Đang dùng', className: 'text-right', render: (a) => a.activeHolderCount },
                {
                  key: 'active',
                  header: 'Trạng thái',
                  render: (a) => <Badge tone={a.active ? 'success' : 'neutral'}>{a.active ? 'Đang bán' : 'Ngừng bán'}</Badge>,
                },
                {
                  key: 'edit',
                  header: '',
                  render: (a) => (
                    <Button variant="ghost" size="xs" onClick={() => setEditing(a)}>
                      Sửa
                    </Button>
                  ),
                },
              ]}
            />
          )}
        </QueryState>
      </Card>
      {editing && <AddonModal key={editing === 'new' ? 'new' : editing.id} addon={editing} onClose={() => setEditing(null)} />}
    </Reveal>
  )
}
