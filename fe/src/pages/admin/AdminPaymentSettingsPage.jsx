import { Landmark } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import SystemPayosCard from '../../features/admin/components/SystemPayosCard.jsx'
import BillingAccountCard from '../../features/admin/components/BillingAccountCard.jsx'

/** Admin payment settings: EduScrib's PayOS account and the VietQR bank account for plan purchases. */
export default function AdminPaymentSettingsPage() {
  return (
    <>
      <PageHeader
        icon={Landmark}
        eyebrow="Quản trị hệ thống"
        title="Cài đặt thanh toán"
        description="Kết nối PayOS để giáo viên thanh toán gói tự động và đặt tài khoản nhận chuyển khoản VietQR. Cấu hình ở đây được ưu tiên hơn biến môi trường."
      />
      <div className="grid grid-cols-1 items-start gap-5 xl:grid-cols-2">
        <Reveal variant="app">
          <SystemPayosCard />
        </Reveal>
        <Reveal variant="app">
          <BillingAccountCard />
        </Reveal>
      </div>
    </>
  )
}
