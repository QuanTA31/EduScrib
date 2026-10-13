import { day } from '../../lib/format.js'

/** Vietnamese warning text for classes whose upcoming sessions overlap (max 3 classes, then "và N lớp khác"). */
export function conflictMessage(conflicts) {
  const shown = conflicts.slice(0, 3).map((c) => `${c.className} (${c.sessionCount} buổi, từ ${day(c.firstStartsAt).format('DD/MM HH:mm')})`)
  const rest = conflicts.length - shown.length
  return `Lịch trùng giờ với: ${shown.join(', ')}${rest > 0 ? ` và ${rest} lớp khác` : ''}`
}
