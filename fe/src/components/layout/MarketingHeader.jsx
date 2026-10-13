import { useEffect, useState } from 'react'
import { AnimatePresence, motion } from 'motion/react'
import { ArrowRight, Menu, X } from 'lucide-react'
import { Link } from 'react-router'
import Button from '../ui/Button.jsx'
import Container from '../ui/Container.jsx'
import Logo from '../ui/Logo.jsx'

// Absolute "/#id" links so the header works on every public page, not only the landing page
const NAV_LINKS = [
  { label: 'Tính năng', href: '/#tinh-nang' },
  { label: 'Module', href: '/#module' },
  { label: 'Học viên & phụ huynh', href: '/#hoc-vien' },
  { label: 'Bảng giá', href: '/bang-gia' },
]

// Sticky public header for the landing page, pricing, teacher pages and errors
export default function MarketingHeader() {
  const [open, setOpen] = useState(false)
  const [scrolled, setScrolled] = useState(false)

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 8)
    onScroll()
    window.addEventListener('scroll', onScroll, { passive: true })
    return () => window.removeEventListener('scroll', onScroll)
  }, [])

  // Lock page scroll while the mobile menu is open
  useEffect(() => {
    document.body.style.overflow = open ? 'hidden' : ''
    return () => {
      document.body.style.overflow = ''
    }
  }, [open])

  return (
    <>
      <header
        className={`sticky top-0 z-50 border-b bg-paper/85 backdrop-blur-md transition-colors ${
          scrolled || open ? 'border-line' : 'border-transparent'
        }`}
      >
        <Container className="flex h-16 items-center justify-between md:h-[72px]">
          <Logo subtitle="Quản lý giảng dạy" />

          <nav aria-label="Điều hướng chính" className="hidden items-center gap-7 lg:flex">
            {NAV_LINKS.map((link) => (
              <a key={link.href} href={link.href} className="text-sm font-medium text-ink-muted transition-colors hover:text-primary">
                {link.label}
              </a>
            ))}
          </nav>

          <div className="hidden items-center gap-3 lg:flex">
            <Link to="/login" className="px-3 py-2 text-sm font-semibold text-ink hover:text-primary">
              Đăng nhập
            </Link>
            <Button to="/register" size="sm">
              Dùng thử miễn phí
            </Button>
          </div>

          <button
            type="button"
            className="-mr-2.5 inline-flex size-11 items-center justify-center rounded-full text-ink lg:hidden"
            aria-label={open ? 'Đóng menu' : 'Mở menu'}
            aria-expanded={open}
            aria-controls="mobile-menu"
            onClick={() => setOpen((value) => !value)}
          >
            {open ? <X className="size-6" strokeWidth={1.75} /> : <Menu className="size-6" strokeWidth={1.75} />}
          </button>
        </Container>
      </header>

      <AnimatePresence>
        {open && (
          <motion.div
            id="mobile-menu"
            initial={{ opacity: 0, y: -8 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: -8 }}
            transition={{ duration: 0.2 }}
            className="fixed inset-x-0 top-16 bottom-0 z-40 flex flex-col overflow-y-auto bg-paper px-5 pt-4 pb-8 lg:hidden"
          >
            <nav aria-label="Điều hướng di động" className="flex flex-col">
              {NAV_LINKS.map((link) => (
                <a
                  key={link.href}
                  href={link.href}
                  onClick={() => setOpen(false)}
                  className="flex items-center justify-between border-b border-line py-4 text-xl font-semibold tracking-tight text-ink"
                >
                  {link.label}
                  <ArrowRight className="size-5 text-ink-muted" strokeWidth={1.75} />
                </a>
              ))}
            </nav>
            <div className="mt-auto flex flex-col gap-3 pt-8">
              <Button to="/login" variant="secondary" size="lg" className="w-full" onClick={() => setOpen(false)}>
                Đăng nhập
              </Button>
              <Button to="/register" size="lg" className="w-full" onClick={() => setOpen(false)}>
                Dùng thử miễn phí
              </Button>
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </>
  )
}
