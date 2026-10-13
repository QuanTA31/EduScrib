import { useStudentClasses } from './api.js'

/**
 * Whether an item of the student portal (session, grade sheet, test, material, report) belongs to the filter.
 * filter: '' (all) | 't:<teacherName>' | 'c:<className>'. Items without a class (materials shared by a teacher)
 * match a class filter through that class's teacher.
 */
export function matchPortalFilter(item, filter, classes = []) {
  if (!filter) return true
  const value = filter.slice(2)
  if (filter.startsWith('t:')) return item.teacherName === value
  if (item.className) return item.className === value
  if (item.classNames?.length) return item.classNames.includes(value)
  return classes.some((c) => c.className === value && c.teacherName === item.teacherName)
}

/** Classes of the student (all teachers), for {@link matchPortalFilter}. */
export const usePortalClasses = () => useStudentClasses().data ?? []
