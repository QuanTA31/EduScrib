import { Reveal } from '../../../components/ui/Reveal.jsx'
import CalendarFeedCard from '../../../features/auth/components/CalendarFeedCard.jsx'

// Settings tab: iCal feed to subscribe from Google / Apple calendar.
export default function CalendarSettingsPage() {
  return (
    <div className="flex max-w-4xl flex-col gap-6">
      <Reveal variant="app">
        <CalendarFeedCard description="Tất cả buổi dạy của bạn, 30 ngày trước đến 8 tuần tới." />
      </Reveal>
    </div>
  )
}
