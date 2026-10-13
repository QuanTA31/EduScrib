import { useMemo, useState } from 'react'
import { toast } from 'sonner'
import Modal from '../../../components/ui/Modal.jsx'
import Button from '../../../components/ui/Button.jsx'
import Avatar from '../../../components/ui/Avatar.jsx'
import { Input } from '../../../components/ui/Field.jsx'
import { EmptyState, SkeletonRows } from '../../../components/ui/Feedback.jsx'
import { useEnroll, useStudents } from '../api.js'
import { errorMessage } from '../../../lib/api.js'

/** Add an existing student of the teacher into a class. */
export default function EnrollModal({ open, onClose, classId, enrolledStudentIds = [] }) {
  const students = useStudents()
  const enroll = useEnroll(classId)
  const [keyword, setKeyword] = useState('')
  const candidates = useMemo(
    () =>
      (students.data ?? [])
        .filter((s) => !enrolledStudentIds.includes(s.id) && s.relationshipStatus !== 'ENDED')
        .filter((s) => s.displayName.toLowerCase().includes(keyword.trim().toLowerCase())),
    [students.data, enrolledStudentIds, keyword],
  )

  return (
    <Modal open={open} onClose={onClose} title="Thêm học viên có sẵn vào lớp" subtitle="Chọn trong danh sách học viên của bạn.">
      <Input
        value={keyword}
        onChange={(e) => setKeyword(e.target.value)}
        placeholder="Tìm theo tên…"
        aria-label="Tìm học viên"
        className="mb-4"
      />
      {students.isPending ? (
        <SkeletonRows rows={3} />
      ) : candidates.length === 0 ? (
        <EmptyState
          title="Không còn học viên để thêm"
          description="Tạo học viên mới ở tab Học viên hoặc gửi mã lớp để học viên xin vào lớp."
        />
      ) : (
        <ul className="divide-y divide-line rounded-md border border-line">
          {candidates.map((s) => (
            <li key={s.id} className="flex items-center justify-between gap-3 px-3 py-2.5">
              <div className="flex min-w-0 items-center gap-3">
                <Avatar name={s.displayName} size="sm" />
                <div className="min-w-0">
                  <p className="truncate text-sm font-medium">{s.displayName}</p>
                  <p className="text-xs text-ink-muted">{s.hasAccount ? 'Có tài khoản' : 'Không tài khoản'}</p>
                </div>
              </div>
              <Button
                variant="solid"
                size="xs"
                disabled={enroll.isPending}
                onClick={() =>
                  enroll.mutate(
                    { studentId: s.id },
                    { onSuccess: () => toast.success(`Đã thêm ${s.displayName} vào lớp`), onError: (e) => toast.error(errorMessage(e)) },
                  )
                }
              >
                Thêm
              </Button>
            </li>
          ))}
        </ul>
      )}
    </Modal>
  )
}
