import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { AnimatePresence, motion } from 'motion/react'
import { Bell } from 'lucide-react'
import { useMarkAllRead, useMarkRead, useNotifications, useUnreadCount } from '../../features/common/api.js'
import { dateTime } from '../../lib/format.js'

export default function NotificationBell() {
  const [open, setOpen] = useState(false)
  const ref = useRef(null)
  const navigate = useNavigate()
  const unread = useUnreadCount()
  const notifications = useNotifications(open)
  const markAll = useMarkAllRead()
  const markRead = useMarkRead()
  const count = unread.data?.count ?? 0

  useEffect(() => {
    if (!open) return undefined
    const close = (event) => ref.current && !ref.current.contains(event.target) && setOpen(false)
    document.addEventListener('mousedown', close)
    return () => document.removeEventListener('mousedown', close)
  }, [open])

  const openItem = (item) => {
    if (!item.read) markRead.mutate(item.id)
    setOpen(false)
    if (item.targetUrl) navigate(item.targetUrl)
  }

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="relative inline-flex size-11 items-center justify-center rounded-full text-ink-muted hover:bg-primary-soft/60 hover:text-ink"
        aria-label={`Thông báo${count ? `, ${count} chưa đọc` : ''}`}
        aria-expanded={open}
      >
        <Bell className="size-[22px]" strokeWidth={1.6} />
        {count > 0 && (
          <span className="absolute top-1.5 right-1.5 inline-flex min-w-4 items-center justify-center rounded-full bg-danger ring-2 ring-paper px-1 text-[10px] font-bold text-white">
            {count > 9 ? '9+' : count}
          </span>
        )}
      </button>
      <AnimatePresence>
        {open && (
          <motion.div
            initial={{ opacity: 0, y: -6, scale: 0.98 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: -6, scale: 0.98 }}
            transition={{ duration: 0.16, ease: [0.22, 1, 0.36, 1] }}
            className="fixed inset-x-3 top-16 z-50 max-h-[70dvh] overflow-hidden rounded-2xl bg-paper shadow-float ring-1 ring-line md:absolute md:inset-x-auto md:top-13 md:right-0 md:w-96 md:origin-top-right"
          >
            <div className="flex items-center justify-between border-b border-line px-4 py-3">
              <p className="text-base font-bold">Thông báo</p>
              {count > 0 && (
                <button type="button" onClick={() => markAll.mutate()} className="text-xs font-medium text-primary hover:underline">
                  Đánh dấu đã đọc hết
                </button>
              )}
            </div>
            <ul className="max-h-[60dvh] divide-y divide-line overflow-y-auto">
              {notifications.data?.length === 0 && <li className="px-4 py-8 text-center text-sm text-ink-muted">Chưa có thông báo</li>}
              {notifications.data?.map((item) => (
                <li key={item.id}>
                  <button
                    type="button"
                    onClick={() => openItem(item)}
                    className={`flex w-full gap-3 px-4 py-3 text-left hover:bg-primary-soft/40 ${item.read ? '' : 'bg-primary-soft/50'}`}
                  >
                    <span className={`mt-1.5 size-2 shrink-0 rounded-full ${item.read ? 'bg-transparent' : 'bg-primary'}`} />
                    <span className="min-w-0">
                      <span className="block text-sm font-medium text-ink">{item.title}</span>
                      {item.body && <span className="mt-0.5 line-clamp-2 block text-xs text-ink-muted">{item.body}</span>}
                      <span className="mt-1 block text-[11px] text-ink-muted">{dateTime(item.createdAt)}</span>
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  )
}
