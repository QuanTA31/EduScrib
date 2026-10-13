import { useState } from 'react'
import { toast } from 'sonner'
import { FileBarChart, FileDown } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import Modal from '../../components/ui/Modal.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import MonthlyReportView from '../../features/reports/MonthlyReportView.jsx'
import { useStudentClasses, useStudentReports } from '../../features/student/api.js'
import PortalFilter from '../../features/student/components/PortalFilter.jsx'
import NoClassState from '../../features/student/components/NoClassState.jsx'
import { matchPortalFilter, usePortalClasses } from '../../features/student/portalFilter.js'
import { downloadFile } from '../../lib/download.js'
import { dateTime } from '../../lib/format.js'

const monthLabel = (month) => `Tháng ${month.slice(5, 7)}/${month.slice(0, 4)}`

export default function StudentReportsPage() {
  const reports = useStudentReports()
  const [open, setOpen] = useState(null)
  const [filter, setFilter] = useState('')
  const classes = usePortalClasses()
  const noClass = useStudentClasses().data?.length === 0
  return (
    <>
      <PageHeader
        icon={FileBarChart}
        eyebrow="Cổng học viên"
        title="Báo cáo học tập định kỳ"
        description="Chuyên cần, điểm, bài kiểm tra và nhận xét của thầy cô theo từng tháng."
        actions={<PortalFilter value={filter} onChange={setFilter} />}
      />
      <QueryState query={reports}>
        {(all) => {
          const list = all.filter((r) => matchPortalFilter(r, filter, classes))
          if (all.length === 0 && noClass) return <NoClassState framed />
          return list.length === 0 ? (
            <EmptyState
              icon={FileBarChart}
              title="Chưa có báo cáo"
              description="Thầy cô gửi báo cáo cuối mỗi tháng, bạn sẽ nhận thông báo."
            />
          ) : (
            <RevealGroup className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-3">
              {list.map((r) => {
                const snap = JSON.parse(r.snapshot)
                return (
                  <RevealItem key={r.id} variant="app">
                    <button
                      type="button"
                      onClick={() => setOpen(r)}
                      className="flex h-full w-full flex-col gap-2 surface rounded-2xl p-5 text-left  hover:ring-1 hover:ring-primary/30"
                    >
                      <span className="text-xs font-semibold uppercase tracking-wide text-ink-muted">{monthLabel(r.month)}</span>
                      <span className="font-semibold">{r.className}</span>
                      <span className="text-sm text-ink-muted">{r.teacherName}</span>
                      <span className="mt-auto flex gap-4 text-sm">
                        <span>
                          Chuyên cần <b>{snap.attendance?.rate == null ? '—' : `${snap.attendance.rate}%`}</b>
                        </span>
                        {snap.grades?.finalScore != null && (
                          <span>
                            Điểm tổng <b>{snap.grades.finalScore}</b>
                          </span>
                        )}
                      </span>
                    </button>
                  </RevealItem>
                )
              })}
            </RevealGroup>
          )
        }}
      </QueryState>
      <Modal
        open={!!open}
        onClose={() => setOpen(null)}
        size="lg"
        title={open ? `${monthLabel(open.month)} · ${open.className}` : ''}
        subtitle={open ? `${open.teacherName} · gửi ${dateTime(open.publishedAt)}` : ''}
        footer={
          open && (
            <Button
              variant="secondary"
              onClick={() => downloadFile(`/student/monthly-reports/${open.id}/pdf`, { open: true }).catch((e) => toast.error(e.message))}
            >
              <FileDown className="size-4" strokeWidth={1.5} /> Tải PDF
            </Button>
          )
        }
      >
        {open && <MonthlyReportView report={open} />}
      </Modal>
    </>
  )
}
