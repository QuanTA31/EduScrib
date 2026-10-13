import { useEffect, useRef, useState } from 'react'
import { NavLink, Outlet, useLocation, useNavigate, useNavigation } from 'react-router'
import { AnimatePresence, LayoutGroup, motion } from 'motion/react'
import { ChevronDown, KeyRound, LogOut, Menu, MoreHorizontal, X } from 'lucide-react'
import Logo from '../ui/Logo.jsx'
import Avatar from '../ui/Avatar.jsx'
import SmoothShrink from '../ui/SmoothShrink.jsx'
import NotificationBell from './NotificationBell.jsx'
import PlanLimitBanner from '../../features/teacher/components/PlanLimitBanner.jsx'
import { NAVIGATION, PORTAL_LABEL, STUDENT_BOTTOM_NAV } from './navigation.js'
import { useAuthStore } from '../../stores/authStore.js'
import { useLogout } from '../../features/auth/api.js'
import { ROLE } from '../../lib/labels.js'

const EASE = [0.22, 1, 0.36, 1]

// One midnight-violet sidebar for every role (teacher, student, admin).
// Groups are separated by a thin rule + small heading (no boxes). The desktop sidebar is compact (36px rows) and
// tightens further on short screens (short ≤820px) to fit the device height; group headings always stay visible and
// the menu scrolls inside itself when it is still taller (the drawer on touch keeps 44px rows and scrolls the same way).
function SidebarNav({ role, onNavigate, compact }) {
  const fit = (classes) => (compact ? classes : '')
  return (
    <nav aria-label="Điều hướng ứng dụng" className={`flex flex-col px-3 py-4 ${fit('lg:py-2 lg:short:py-1')}`}>
      {NAVIGATION[role].map((group, idx) => (
        <div key={group.heading} className={`pb-3 ${fit('lg:pb-1.5 lg:short:pb-1')}`}>
          {/* Divider aligned with the rule under the logo (20px from the sidebar edge) */}
          {idx > 0 && <div className={`mx-2 mb-3 border-t border-white/8 ${fit('lg:mb-1.5 lg:short:mb-1')}`} />}
          <p className={`mb-1.5 px-3 text-[10px] font-bold uppercase tracking-[0.14em] text-white/40 ${fit('lg:mb-1')}`}>
            {group.heading}
          </p>
          <ul className={`flex flex-col gap-1 ${fit('lg:gap-0.5')}`}>
            {group.items.map((item) => (
              <li key={item.to}>
                <NavLink
                  to={item.to}
                  end={item.end}
                  onClick={onNavigate}
                  className={({ isActive }) =>
                    `relative flex min-h-11 items-center gap-3 rounded-xl px-3 text-[15px] transition-colors duration-200 ${fit('lg:min-h-9 lg:short:min-h-8')} ${
                      isActive ? 'font-semibold text-white' : 'text-white/75 hover:bg-white/8 hover:text-white'
                    }`
                  }
                >
                  {({ isActive }) => (
                    <>
                      {/* The indigo pill slides to the new item when the route changes */}
                      {isActive && (
                        <motion.span
                          layoutId="sidebar-active"
                          className="absolute inset-0 rounded-xl bg-primary shadow-[0_8px_20px_-6px_rgb(79_70_229_/_0.7)]"
                          transition={{ type: 'spring', stiffness: 420, damping: 38 }}
                          aria-hidden="true"
                        />
                      )}
                      <item.icon className="relative size-5 shrink-0" strokeWidth={1.6} aria-hidden="true" />
                      <span className="relative">{item.label}</span>
                    </>
                  )}
                </NavLink>
              </li>
            ))}
          </ul>
        </div>
      ))}
    </nav>
  )
}

function SidebarFooter({ user, compact }) {
  const logout = useLogout()
  const navigate = useNavigate()
  return (
    <div className={`flex items-center gap-3 px-5 py-4 ${compact ? 'lg:short:py-2' : ''}`}>
      <Avatar name={user.displayName} size="sm" tone="dark" />
      <div className="min-w-0 flex-1 leading-tight">
        <p className="truncate text-sm font-semibold text-white">{user.displayName}</p>
        <p className="text-xs text-white/55">{ROLE[user.role]}</p>
      </div>
      <button
        type="button"
        onClick={() => logout.mutate(undefined, { onSettled: () => navigate('/login') })}
        className="inline-flex size-11 shrink-0 items-center justify-center rounded-full text-white/70 hover:bg-white/10 hover:text-white md:size-9"
        aria-label="Đăng xuất"
      >
        <LogOut className="size-[18px]" strokeWidth={1.75} />
      </button>
    </div>
  )
}

function SidebarPanel({ id, user, home, onNavigate, closeButton, compact = false }) {
  const scrollRef = useRef(null)
  const { pathname } = useLocation()

  // When the menu is taller than the screen, keep the active item visible
  useEffect(() => {
    const active = scrollRef.current?.querySelector('a[aria-current="page"]')
    active?.scrollIntoView({ block: 'nearest' })
  }, [pathname])

  return (
    <div className="flex h-full flex-col bg-night">
      <div className={`flex items-center justify-between gap-2 px-5 pt-5 pb-4 ${compact ? 'lg:short:pt-4 lg:short:pb-3' : ''}`}>
        <Logo tone="dark" to={home} subtitle={PORTAL_LABEL[user.role]} />
        {closeButton}
      </div>
      <div className="mx-5 border-t border-white/8" />
      {/* layoutScroll: motion accounts for the menu's own scroll offset when animating the active pill */}
      <motion.div layoutScroll ref={scrollRef} className="scrollbar-dark min-h-0 flex-1 overflow-y-auto">
        {/* Separate layout group per panel so the active pill never flies between desktop sidebar and drawer */}
        <LayoutGroup id={id}>
          <SidebarNav role={user.role} onNavigate={onNavigate} compact={compact} />
        </LayoutGroup>
      </motion.div>
      <div className="mx-5 border-t border-white/8" />
      <SidebarFooter user={user} compact={compact} />
    </div>
  )
}

function UserMenu({ user }) {
  const [open, setOpen] = useState(false)
  const ref = useRef(null)
  const logout = useLogout()
  const navigate = useNavigate()

  useEffect(() => {
    if (!open) return undefined
    const close = (event) => ref.current && !ref.current.contains(event.target) && setOpen(false)
    document.addEventListener('mousedown', close)
    return () => document.removeEventListener('mousedown', close)
  }, [open])

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="flex min-h-11 items-center gap-2.5 rounded-full py-1 pr-1 pl-1 hover:bg-primary-soft/60 md:pr-3"
        aria-expanded={open}
        aria-label="Tài khoản"
      >
        <Avatar name={user.displayName} size="md" tone="solid" />
        <span className="hidden text-left leading-tight md:block">
          <span className="block max-w-44 truncate text-sm font-bold text-ink">{user.displayName}</span>
          <span className="mt-0.5 inline-block rounded-full bg-primary-soft px-2 text-[11px] font-semibold text-primary">
            {ROLE[user.role]}
          </span>
        </span>
        <ChevronDown className="hidden size-4 text-ink-muted md:block" strokeWidth={1.75} />
      </button>
      <AnimatePresence>
        {open && (
          <motion.div
            initial={{ opacity: 0, y: -6, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: -6, scale: 0.97 }}
            transition={{ duration: 0.16, ease: EASE }}
            className="absolute top-13 right-0 z-50 w-56 origin-top-right overflow-hidden rounded-2xl bg-paper py-1.5 shadow-float ring-1 ring-line"
          >
            <button
              type="button"
              onClick={() => {
                setOpen(false)
                navigate('/change-password')
              }}
              className="flex min-h-11 w-full items-center gap-2.5 px-4 text-sm text-ink hover:bg-primary-soft/60"
            >
              <KeyRound className="size-4" strokeWidth={1.75} /> Đổi mật khẩu
            </button>
            <button
              type="button"
              onClick={() => logout.mutate(undefined, { onSettled: () => navigate('/login') })}
              className="flex min-h-11 w-full items-center gap-2.5 px-4 text-sm text-danger hover:bg-danger/5"
            >
              <LogOut className="size-4" strokeWidth={1.75} /> Đăng xuất
            </button>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  )
}

export default function AppShell() {
  const user = useAuthStore((s) => s.user)
  const [drawerOpen, setDrawerOpen] = useState(false)
  const location = useLocation()
  // True while a code-split page (or route data) is loading after a link click
  const loadingPage = useNavigation().state === 'loading'
  const isStudent = user.role === 'STUDENT'
  const home = { TEACHER: '/app', STUDENT: '/learn', ADMIN: '/admin' }[user.role]

  // Drawer links close the drawer themselves (onNavigate); here we only reset the scroll position
  // (instant: html has scroll-behavior smooth, which would visibly scroll up through the old page)
  useEffect(() => {
    window.scrollTo({ top: 0, behavior: 'instant' })
  }, [location.pathname])

  return (
    <div className="min-h-dvh bg-app">
      {loadingPage && (
        <div className="fixed inset-x-0 top-0 z-50 h-0.5 overflow-hidden bg-primary-soft" role="progressbar" aria-label="Đang tải trang">
          <div className="h-full w-1/3 animate-[page-loading_1s_ease-in-out_infinite] bg-primary" />
        </div>
      )}
      {/* layoutScroll on a position: fixed element marks it as a scroll root for motion, so the active pill ignores
          the window scroll reset on navigation (otherwise it sweeps in from far below after a click low on a long page) */}
      <motion.aside layoutScroll className="fixed inset-y-0 left-0 z-30 hidden w-[260px] lg:block">
        <SidebarPanel id="sidebar" user={user} home={home} compact />
      </motion.aside>

      <header className="fixed top-0 right-0 left-0 z-40 flex h-16 items-center justify-between border-b border-line/70 bg-paper/85 px-3 backdrop-blur-md md:h-[72px] md:px-6 lg:left-[260px] lg:px-8">
        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={() => setDrawerOpen(true)}
            className="inline-flex size-11 items-center justify-center rounded-full text-ink hover:bg-primary-soft/60 lg:hidden"
            aria-label="Mở menu"
          >
            <Menu className="size-5" strokeWidth={1.75} />
          </button>
          <Logo to={home} className="lg:hidden" />
        </div>
        <div className="flex items-center gap-1 md:gap-2">
          <NotificationBell />
          <span className="mx-1 hidden h-8 w-px bg-line md:block" aria-hidden="true" />
          <UserMenu user={user} />
        </div>
      </header>

      <AnimatePresence>
        {drawerOpen && (
          <div className="fixed inset-0 z-50 lg:hidden">
            <motion.div
              className="absolute inset-0 bg-night/50"
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              onClick={() => setDrawerOpen(false)}
            />
            <motion.aside
              initial={{ x: '-100%' }}
              animate={{ x: 0 }}
              exit={{ x: '-100%' }}
              transition={{ duration: 0.2 }}
              className="absolute inset-y-0 left-0 w-[280px] max-w-[85vw]"
            >
              <SidebarPanel
                id="drawer"
                user={user}
                home={home}
                onNavigate={() => setDrawerOpen(false)}
                closeButton={
                  <button
                    type="button"
                    onClick={() => setDrawerOpen(false)}
                    className="inline-flex size-11 items-center justify-center rounded-full text-white/80 hover:bg-white/10"
                    aria-label="Đóng menu"
                  >
                    <X className="size-5" strokeWidth={1.75} />
                  </button>
                }
              />
            </motion.aside>
          </div>
        )}
      </AnimatePresence>

      <main className={`px-4 pt-22 md:px-6 md:pt-[104px] lg:ml-[260px] lg:px-8 ${isStudent ? 'pb-28 lg:pb-12' : 'pb-12'}`}>
        {/* Teachers over a plan limit (after expiry/downgrade) see a warning on every page; only teachers query usage */}
        {user.role === 'TEACHER' && <PlanLimitBanner />}
        {/* Each page fades in when the route changes (pages also reveal their blocks with Reveal) */}
        <motion.div
          key={location.pathname}
          className="mx-auto max-w-7xl"
          initial={{ opacity: 0, y: 8 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.25, ease: EASE }}
        >
          {/* A filter that empties a long list glides the page up instead of snapping (reset per route by the key above) */}
          <SmoothShrink>
            <Outlet />
          </SmoothShrink>
        </motion.div>
      </main>

      {isStudent && (
        <nav
          aria-label="Điều hướng nhanh"
          className="fixed inset-x-0 bottom-0 z-40 grid grid-cols-6 border-t border-line bg-paper/95 pb-[env(safe-area-inset-bottom)] backdrop-blur-md lg:hidden"
        >
          {STUDENT_BOTTOM_NAV.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              className={({ isActive }) =>
                `flex min-h-16 flex-col items-center justify-center gap-1 text-[11px] transition-colors duration-200 ${
                  isActive ? 'font-bold text-primary' : 'text-ink-muted'
                }`
              }
            >
              <item.icon className="size-[22px]" strokeWidth={1.6} aria-hidden="true" />
              {item.short ?? item.label}
            </NavLink>
          ))}
          <button
            type="button"
            onClick={() => setDrawerOpen(true)}
            className="flex min-h-16 flex-col items-center justify-center gap-1 text-[11px] text-ink-muted"
          >
            <MoreHorizontal className="size-[22px]" strokeWidth={1.6} aria-hidden="true" />
            Thêm
          </button>
        </nav>
      )}
    </div>
  )
}
