import { Select } from '../../../components/ui/Field.jsx'
import { usePortalClasses } from '../portalFilter.js'

// One select to narrow a portal page to a teacher or a class (see matchPortalFilter); hidden with a single class
export default function PortalFilter({ value, onChange, className = '' }) {
  const classes = usePortalClasses()
  if (classes.length < 2) return null
  const teachers = [...new Map(classes.map((c) => [c.teacherName, c])).values()]
  return (
    <Select value={value} onChange={(e) => onChange(e.target.value)} aria-label="Lọc theo thầy cô hoặc lớp" className={`sm:max-w-72 ${className}`}>
      <option value="">Tất cả thầy cô & lớp</option>
      {teachers.length > 1 && (
        <optgroup label="Thầy cô">
          {teachers.map((t) => (
            <option key={t.teacherName} value={`t:${t.teacherName}`}>
              {t.teacherName}
              {t.subjectName ? ` · ${t.subjectName}` : ''}
            </option>
          ))}
        </optgroup>
      )}
      <optgroup label="Lớp">
        {classes.map((c) => (
          <option key={c.classId} value={`c:${c.className}`}>
            {c.className} · {c.teacherName}
          </option>
        ))}
      </optgroup>
    </Select>
  )
}
