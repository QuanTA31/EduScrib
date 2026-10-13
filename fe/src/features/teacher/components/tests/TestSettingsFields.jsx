import Chip from '../../../../components/ui/Chip.jsx'
import { Checkbox, Field, Input, Select, Textarea } from '../../../../components/ui/Field.jsx'
import { useClasses } from '../../api.js'
import { RESULT_VISIBILITY, SCORE_POLICY } from '../../../../lib/labels.js'

/** Settings of a test (title, classes, timing, attempts, results, shuffling); used by the wizard and the settings modal. */
export default function TestSettingsFields({ register, errors, classIds, onToggleClass }) {
  const classes = useClasses()
  return (
    <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
      <Field label="Tên bài thi" required className="sm:col-span-2" error={errors?.title && 'Nhập tên bài thi'}>
        {(id) => <Input id={id} placeholder="VD: Kiểm tra 15 phút – Phân số" {...register('title', { required: true })} />}
      </Field>
      <Field label="Hướng dẫn cho học viên" className="sm:col-span-2">
        {(id) => <Textarea id={id} rows={2} placeholder="VD: Chọn một đáp án đúng cho mỗi câu." {...register('description')} />}
      </Field>
      <fieldset className="sm:col-span-2">
        <legend className="mb-1.5 text-sm font-semibold text-ink">Giao cho lớp</legend>
        <p className="mb-2 text-xs text-ink-muted">Học viên có tài khoản trong các lớp đã chọn thấy bài ở mục Bài kiểm tra.</p>
        <div className="flex flex-wrap gap-2">
          {classes.data
            ?.filter((c) => c.classStatus !== 'CANCELLED' || classIds.includes(c.id))
            .map((c) => (
              <Chip key={c.id} active={classIds.includes(c.id)} onClick={() => onToggleClass(c.id)}>
                {c.className}
              </Chip>
            ))}
          {classes.data?.length === 0 && <p className="text-sm text-ink-muted">Chưa có lớp nào.</p>}
        </div>
      </fieldset>
      <Field label="Thời gian làm bài (phút)" hint="Để trống = không giới hạn">
        {(id) => <Input id={id} type="number" min="1" max="600" {...register('durationMinutes')} />}
      </Field>
      <Field label="Số lượt làm mỗi người">
        {(id) => <Input id={id} type="number" min="1" max="20" {...register('maxAttemptsPerTaker')} />}
      </Field>
      <Field label="Mở từ">{(id) => <Input id={id} type="datetime-local" {...register('opensAt')} />}</Field>
      <Field label="Đóng lúc">{(id) => <Input id={id} type="datetime-local" {...register('closesAt')} />}</Field>
      <Field label="Sau khi nộp, học viên thấy">
        {(id) => (
          <Select id={id} {...register('resultVisibility')}>
            {Object.entries(RESULT_VISIBILITY).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </Select>
        )}
      </Field>
      <Field label="Điểm đưa vào bảng điểm" hint="Khi người làm có nhiều lượt">
        {(id) => (
          <Select id={id} {...register('scorePolicy')}>
            {Object.entries(SCORE_POLICY).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </Select>
        )}
      </Field>
      <div className="flex flex-col gap-1 sm:col-span-2 sm:flex-row sm:gap-6">
        <Checkbox label="Trộn thứ tự câu hỏi" {...register('shuffleQuestions')} />
        <Checkbox label="Trộn thứ tự phương án" {...register('shuffleChoices')} />
      </div>
      <Checkbox
        className="sm:col-span-2"
        label="Chỉ học viên đăng nhập của lớp"
        description="Tắt để chia sẻ bằng link + mã làm bài, người làm chỉ cần nhập tên (không cần tài khoản)."
        {...register('requiresLogin')}
      />
    </div>
  )
}
