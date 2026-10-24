import { Outlet, useLocation, useNavigate } from 'react-router'
import { CalendarDays, Gem, Landmark, Settings, UserRound } from 'lucide-react'
import PageHeader from '../../../components/ui/PageHeader.jsx'
import Tabs from '../../../components/ui/Tabs.jsx'

const TABS = [
  { value: 'profile', label: 'Hồ sơ & trang giới thiệu', icon: UserRound },
  { value: 'payments', label: 'Thu học phí', icon: Landmark },
  { value: 'calendar', label: 'Đồng bộ lịch', icon: CalendarDays },
  { value: 'account', label: 'Gói & tài khoản', icon: Gem },
]

// Shared frame of the teacher settings pages: header + tab bar, the active tab is the last URL segment.
export default function SettingsLayout() {
  const { pathname } = useLocation()
  const navigate = useNavigate()
  const current = pathname.split('/').filter(Boolean).at(2) ?? 'profile'
  return (
    <>
      <PageHeader
        eyebrow="Hệ thống & bảo mật"
        icon={Settings}
        title="Cài đặt"
        description="Hồ sơ giới thiệu, thu học phí, đồng bộ lịch, gói đang dùng và bảo mật tài khoản."
      />
      <Tabs tabs={TABS} value={current} onChange={(value) => navigate(`/app/settings/${value}`)} className="mb-6" />
      <Outlet />
    </>
  )
}
