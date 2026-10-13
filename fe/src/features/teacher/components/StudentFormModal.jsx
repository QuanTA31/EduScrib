import { useMemo } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Checkbox, Field, Input, Select, Textarea } from '../../../components/ui/Field.jsx'
import { useClasses, useCreateStudent, useUpdateStudent } from '../api.js'
import { errorMessage } from '../../../lib/api.js'

/**
 * Create an account-less student ("management only": the teacher tracks attendance/tuition, no notifications),
 * or edit the teacher's own fields of a student. Names of students with an account are set by the student.
 */
export default function StudentFormModal({ open, onClose, student, defaultClassId }) {
  const editing = !!student
  const canRename = !editing || student.createdByMe
  const classes = useClasses()
  const create = useCreateStudent()
  const update = useUpdateStudent()
  const values = useMemo(
    () =>
      editing
        ? {
            displayName: student.displayName,
            dateOfBirth: student.dateOfBirth ?? '',
            guardianEmail: student.guardianEmail ?? '',
            relationshipStatus: student.relationshipStatus,
            guardianNotificationsEnabled: student.guardianNotificationsEnabled,
            privateNote: student.privateNote ?? '',
            studentCode: student.studentCode ?? '',
            guardianName: student.guardianName ?? '',
            guardianPhone: student.guardianPhone ?? '',
          }
        : {
            displayName: '',
            dateOfBirth: '',
            guardianEmail: '',
            classId: defaultClassId ?? '',
            guardianConsentConfirmed: true,
            privateNote: '',
            studentCode: '',
            guardianName: '',
            guardianPhone: '',
          },
    [editing, student, defaultClassId],
  )
  const { register, handleSubmit, formState } = useForm({ values })

  const onSubmit = (v) => {
    const clean = {
      ...v,
      dateOfBirth: v.dateOfBirth || null,
      guardianEmail: v.guardianEmail || null,
      privateNote: v.privateNote || null,
      guardianName: v.guardianName.trim(),
      guardianPhone: v.guardianPhone.trim(),
      // Create: empty = generate a code. Update: empty string clears it.
      studentCode: editing ? v.studentCode.trim() : v.studentCode.trim() || null,
    }
    const mutation = editing ? update : create
    const body = editing ? { id: student.id, ...clean } : { ...clean, classId: v.classId ? Number(v.classId) : null }
    mutation.mutate(body, {
      onSuccess: () => {
        toast.success(editing ? 'Đã cập nhật học viên' : 'Đã thêm học viên')
        onClose()
      },
      onError: (e) => toast.error(errorMessage(e)),
    })
  }

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={editing ? `Học viên: ${student.displayName}` : 'Thêm học viên (không cần tài khoản)'}
      subtitle={
        editing
          ? undefined
          : 'Dùng khi bạn chỉ cần điểm danh và tính học phí. Học viên không nhận thông báo; bạn tự báo qua Zalo/điện thoại.'
      }
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={handleSubmit(onSubmit)} disabled={create.isPending || update.isPending}>
            {editing ? 'Lưu' : 'Thêm học viên'}
          </Button>
        </>
      }
    >
      <form className="grid grid-cols-1 gap-4 md:grid-cols-2" onSubmit={handleSubmit(onSubmit)} noValidate>
        <Field
          label="Tên học viên"
          required
          className="md:col-span-2"
          hint={canRename ? undefined : 'Học viên có tài khoản tự đặt tên hiển thị; bạn không sửa được.'}
          error={formState.errors.displayName?.message}
        >
          {(id) => <Input id={id} disabled={!canRename} {...register('displayName', { required: 'Nhập tên học viên' })} />}
        </Field>
        {canRename && <Field label="Ngày sinh">{(id) => <Input id={id} type="date" {...register('dateOfBirth')} />}</Field>}
        <Field label="Mã học viên" hint={editing ? 'Chỉ bạn thấy; để trống để xoá mã' : 'Để trống để tự sinh (HV-0001…)'}>
          {(id) => <Input id={id} placeholder="HV-0001" {...register('studentCode')} />}
        </Field>
        <Field label="Tên phụ huynh" hint="Chỉ bạn thấy">
          {(id) => <Input id={id} {...register('guardianName')} />}
        </Field>
        <Field label="SĐT phụ huynh" error={formState.errors.guardianPhone?.message}>
          {(id) => (
            <Input
              id={id}
              type="tel"
              inputMode="tel"
              {...register('guardianPhone', { pattern: { value: /^$|^[0-9+ .()-]{8,20}$/, message: 'Số điện thoại không hợp lệ' } })}
            />
          )}
        </Field>
        {canRename && (
          <Field label="Email phụ huynh" hint="Tuỳ chọn, chỉ dùng để liên hệ">
            {(id) => <Input id={id} type="email" {...register('guardianEmail')} />}
          </Field>
        )}
        {!editing && (
          <Field label="Thêm vào lớp">
            {(id) => (
              <Select id={id} {...register('classId')}>
                <option value="">— Chưa xếp lớp —</option>
                {classes.data
                  ?.filter((c) => c.classStatus === 'ACTIVE' || c.classStatus === 'PAUSED')
                  .map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.className}
                    </option>
                  ))}
              </Select>
            )}
          </Field>
        )}
        {editing && (
          <Field label="Trạng thái học với bạn">
            {(id) => (
              <Select id={id} {...register('relationshipStatus')}>
                <option value="ACTIVE">Đang học</option>
                <option value="PAUSED">Tạm nghỉ</option>
                <option value="ENDED">Đã nghỉ</option>
              </Select>
            )}
          </Field>
        )}
        <Field label="Ghi chú riêng" hint="Chỉ bạn nhìn thấy" className="md:col-span-2">
          {(id) => <Textarea id={id} rows={2} {...register('privateNote')} />}
        </Field>
        {!editing && (
          <Checkbox
            className="md:col-span-2"
            label="Phụ huynh đã đồng ý cho tôi lưu thông tin của học viên"
            description="Theo Nghị định 13/2023/NĐ-CP về bảo vệ dữ liệu cá nhân của trẻ em."
            {...register('guardianConsentConfirmed')}
          />
        )}
        {editing && student.createdByMe && (
          <Checkbox
            className="md:col-span-2"
            label="Gửi email nhắc cho phụ huynh"
            description="Mặc định tắt với học viên không tài khoản."
            {...register('guardianNotificationsEnabled')}
          />
        )}
      </form>
    </Modal>
  )
}
