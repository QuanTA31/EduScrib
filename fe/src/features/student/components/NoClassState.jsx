import { School } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import { EmptyState } from '../../../components/ui/Feedback.jsx'

/** Empty state for a student who is not in any class yet, with a CTA to join one by code. `framed` wraps it in a surface card. */
export default function NoClassState({ framed = false }) {
  const state = (
    <EmptyState
      icon={School}
      title="Bạn chưa ở lớp nào"
      description="Nhập mã lớp thầy cô gửi, hoặc mã nhận hồ sơ nếu thầy cô đã tạo sẵn cho bạn."
      action={
        <Button variant="solid" to="/learn/join">
          Vào lớp bằng mã
        </Button>
      }
    />
  )
  return framed ? <div className="surface rounded-3xl">{state}</div> : state
}
