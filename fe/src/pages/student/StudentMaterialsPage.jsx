import { useState } from 'react'
import { toast } from 'sonner'
import { Download, FileImage, FileText, Library, Search } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Badge from '../../components/ui/Badge.jsx'
import { Card } from '../../components/ui/Card.jsx'
import { Input } from '../../components/ui/Field.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useStudentClasses, useStudentMaterials } from '../../features/student/api.js'
import PortalFilter from '../../features/student/components/PortalFilter.jsx'
import NoClassState from '../../features/student/components/NoClassState.jsx'
import { matchPortalFilter, usePortalClasses } from '../../features/student/portalFilter.js'
import { downloadFile } from '../../lib/download.js'
import { date, fileSize } from '../../lib/format.js'

export default function StudentMaterialsPage() {
  const materials = useStudentMaterials()
  const [query, setQuery] = useState('')
  const [filter, setFilter] = useState('')
  const classes = usePortalClasses()
  const noClass = useStudentClasses().data?.length === 0
  const open = (m) =>
    downloadFile(`/student/materials/${m.id}/file`, {
      open: m.contentType === 'application/pdf' || m.contentType?.startsWith('image/'),
      fallbackName: m.fileName,
    }).catch((e) => toast.error(e.message))
  return (
    <>
      <PageHeader
        icon={Library}
        eyebrow="Cổng học viên"
        title="Kho tài liệu học tập"
        description="Tài liệu thầy cô chia sẻ cho lớp hoặc riêng cho bạn."
      />
      <Reveal variant="app">
        <Card>
          <div className="flex flex-col gap-3 border-b border-line px-5 py-3.5 sm:flex-row sm:items-center sm:justify-between">
            <div className="relative sm:w-80">
              <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-muted" strokeWidth={1.5} />
              <Input
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Tìm tài liệu…"
                aria-label="Tìm tài liệu"
                className="pl-9"
              />
            </div>
            <PortalFilter value={filter} onChange={setFilter} />
          </div>
          <QueryState query={materials}>
            {(list) => {
              const rows = list.filter(
                (m) => m.title.toLowerCase().includes(query.trim().toLowerCase()) && matchPortalFilter(m, filter, classes),
              )
              if (list.length === 0 && noClass) return <NoClassState />
              return rows.length === 0 ? (
                <EmptyState icon={Library} title="Chưa có tài liệu" description="Khi thầy cô chia sẻ tài liệu, bạn sẽ thấy ở đây." />
              ) : (
                <ul className="divide-y divide-line">
                  {rows.map((m) => {
                    const Icon = m.contentType?.startsWith('image/') ? FileImage : FileText
                    return (
                      <li key={m.id}>
                        <button
                          type="button"
                          onClick={() => open(m)}
                          className="flex w-full items-center gap-3 px-5 py-3 text-left hover:bg-app/60"
                        >
                          <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-md bg-primary-soft text-primary">
                            <Icon className="size-5" strokeWidth={1.5} />
                          </span>
                          <span className="min-w-0 flex-1">
                            <span className="block truncate font-medium">{m.title}</span>
                            <span className="block text-xs text-ink-muted">
                              {m.teacherName} · {fileSize(m.sizeBytes)} · {date(m.sharedAt)}
                            </span>
                            {m.description && <span className="line-clamp-1 block text-xs text-ink-muted">{m.description}</span>}
                            <span className="mt-1 flex flex-wrap gap-1">
                              {m.classNames.length ? (
                                m.classNames.map((c) => <Badge key={c}>{c}</Badge>)
                              ) : (
                                <Badge tone="info">Chia sẻ riêng</Badge>
                              )}
                            </span>
                          </span>
                          <Download className="size-4 shrink-0 text-ink-muted" strokeWidth={1.5} />
                        </button>
                      </li>
                    )
                  })}
                </ul>
              )
            }}
          </QueryState>
        </Card>
      </Reveal>
    </>
  )
}
