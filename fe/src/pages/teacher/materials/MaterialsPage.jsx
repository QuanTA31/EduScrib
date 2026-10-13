import { useRef, useState } from 'react'
import { Link } from 'react-router'
import { toast } from 'sonner'
import {
  Download,
  Eye,
  FileArchive,
  FileImage,
  FileText,
  Folder,
  FolderOpen,
  FolderPlus,
  Library,
  Pencil,
  ScanLine,
  Search,
  Share2,
  Trash2,
  Upload,
} from 'lucide-react'
import PageHeader from '../../../components/ui/PageHeader.jsx'
import Button from '../../../components/ui/Button.jsx'
import Badge from '../../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { Input, Select } from '../../../components/ui/Field.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import ScanModal from '../../../features/teacher/components/materials/ScanModal.jsx'
import MaterialModal from '../../../features/teacher/components/materials/MaterialModal.jsx'
import {
  useDeleteFolder,
  useFolders,
  useMaterialTags,
  useMaterials,
  useSaveFolder,
  useStorageUsage,
  useUploadMaterial,
} from '../../../features/teacher/api.js'
import { errorMessage } from '../../../lib/api.js'
import { downloadFile } from '../../../lib/download.js'
import { date, fileSize } from '../../../lib/format.js'

const ALL = 'all'
const ROOT = 'root'

function FolderTree({ folders, current, onSelect }) {
  const save = useSaveFolder()
  const remove = useDeleteFolder()
  const byParent = folders.reduce((map, f) => ({ ...map, [f.parentFolderId ?? ROOT]: [...(map[f.parentFolderId ?? ROOT] ?? []), f] }), {})
  const rename = (f) => {
    const name = window.prompt('Tên thư mục', f.folderName)
    if (name?.trim())
      save.mutate({ id: f.id, folderName: name.trim(), parentFolderId: f.parentFolderId }, { onError: (e) => toast.error(errorMessage(e)) })
  }
  const renderLevel = (parent, depth) =>
    (byParent[parent] ?? []).map((f) => (
      <li key={f.id}>
        <div
          className={`group flex items-center justify-between rounded-md pr-1 ${current === String(f.id) ? 'bg-primary-soft text-primary' : 'hover:bg-app'}`}
        >
          <button
            type="button"
            onClick={() => onSelect(String(f.id))}
            className="flex min-h-10 min-w-0 flex-1 items-center gap-2 px-2 text-left text-sm"
            style={{ paddingLeft: 8 + depth * 14 }}
          >
            {current === String(f.id) ? (
              <FolderOpen className="size-4 shrink-0" strokeWidth={1.5} />
            ) : (
              <Folder className="size-4 shrink-0" strokeWidth={1.5} />
            )}
            <span className="truncate">{f.folderName}</span>
            <span className="text-xs text-ink-muted">{f.materialCount}</span>
          </button>
          <span className="flex shrink-0 lg:hidden lg:group-focus-within:flex lg:group-hover:flex">
            <Button variant="ghost" size="icon" aria-label="Đổi tên thư mục" onClick={() => rename(f)}>
              <Pencil className="size-3.5" strokeWidth={1.5} />
            </Button>
            <Button
              variant="danger-ghost"
              size="icon"
              aria-label="Xoá thư mục"
              onClick={() =>
                window.confirm(`Xoá thư mục "${f.folderName}"?`) &&
                remove.mutate(f.id, {
                  onSuccess: () => current === String(f.id) && onSelect(ALL),
                  onError: (e) => toast.error(errorMessage(e)),
                })
              }
            >
              <Trash2 className="size-3.5" strokeWidth={1.5} />
            </Button>
          </span>
        </div>
        {byParent[f.id] && <ul>{renderLevel(f.id, depth + 1)}</ul>}
      </li>
    ))
  return <ul className="flex flex-col gap-0.5">{renderLevel(ROOT, 0)}</ul>
}

export default function MaterialsPage() {
  const [folder, setFolder] = useState(ALL)
  const [query, setQuery] = useState('')
  const [tagId, setTagId] = useState('')
  const [scanning, setScanning] = useState(false)
  const [open, setOpen] = useState(null)
  const fileInput = useRef(null)
  const folders = useFolders()
  const tags = useMaterialTags()
  const storage = useStorageUsage()
  const saveFolder = useSaveFolder()
  const upload = useUploadMaterial()
  const folderId = folder !== ALL && folder !== ROOT ? folder : undefined
  const materials = useMaterials({
    ...(query.trim() ? { q: query.trim() } : folder === ALL ? { all: true } : folderId ? { folderId } : {}),
    ...(tagId ? { tagId } : {}),
  })

  const uploadFiles = async (files) => {
    for (const file of files) {
      const form = new FormData()
      form.append('file', file)
      if (folderId) form.append('folderId', folderId)
      try {
        await upload.mutateAsync(form)
        toast.success(`Đã tải lên ${file.name}`)
      } catch (e) {
        toast.error(`${file.name}: ${errorMessage(e)}`)
      }
    }
  }

  const newFolder = () => {
    const name = window.prompt('Tên thư mục mới')
    if (name?.trim())
      saveFolder.mutate(
        { folderName: name.trim(), parentFolderId: folderId ? Number(folderId) : null },
        { onSuccess: (f) => setFolder(String(f.id)), onError: (e) => toast.error(errorMessage(e)) },
      )
  }

  const used = storage.data?.usedBytes ?? 0
  const limit = storage.data?.limitBytes

  return (
    <>
      <PageHeader
        icon={Library}
        eyebrow="Học liệu"
        title="Kho tài liệu & quét OCR"
        description="Kho tài liệu theo thư mục và tag, tìm cả nội dung chữ trong tài liệu quét; chia sẻ cho lớp hoặc từng học viên."
        actions={
          <>
            <Button variant="secondary" size="sm" onClick={() => setScanning(true)}>
              <ScanLine className="size-4" strokeWidth={1.5} /> Quét tài liệu
            </Button>
            <Button variant="solid" size="sm" onClick={() => fileInput.current?.click()} disabled={upload.isPending}>
              <Upload className="size-4" strokeWidth={1.5} /> Tải lên
            </Button>
            <input
              ref={fileInput}
              type="file"
              multiple
              className="sr-only"
              onChange={(e) => (uploadFiles([...e.target.files]), (e.target.value = ''))}
            />
          </>
        }
      />
      <div className="grid grid-cols-1 gap-5 lg:grid-cols-[18rem_1fr]">
        <Reveal variant="app">
          <Card>
            <CardHeader
              title="Thư mục"
              actions={
                <Button variant="ghost" size="icon" aria-label="Thư mục mới" onClick={newFolder}>
                  <FolderPlus className="size-4" strokeWidth={1.5} />
                </Button>
              }
            />
            <CardBody className="flex flex-col gap-1 p-2">
              {[
                [ALL, 'Tất cả tài liệu'],
                [ROOT, 'Chưa xếp thư mục'],
              ].map(([value, label]) => (
                <button
                  key={value}
                  type="button"
                  onClick={() => setFolder(value)}
                  className={`flex min-h-10 items-center gap-2 rounded-md px-2 text-left text-sm ${folder === value ? 'bg-primary-soft font-medium text-primary' : 'hover:bg-app'}`}
                >
                  <Library className="size-4" strokeWidth={1.5} /> {label}
                </button>
              ))}
              <QueryState query={folders}>{(list) => <FolderTree folders={list} current={folder} onSelect={setFolder} />}</QueryState>
            </CardBody>
            <CardBody className="border-t border-line text-xs text-ink-muted">
              Đã dùng {fileSize(used)}
              {limit != null && ` / ${fileSize(limit)}`}
              {limit != null && (
                <div className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-app">
                  <div
                    className={`h-full ${used >= limit ? 'bg-danger' : used / limit >= 0.8 ? 'bg-warning' : 'bg-primary'}`}
                    style={{ width: `${Math.min(100, (used / limit) * 100)}%` }}
                  />
                </div>
              )}
              {storage.data && used > 0 && (
                <dl className="mt-3 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1">
                  {[
                    ['Tài liệu', storage.data.documentBytes, 'bg-primary'],
                    ['Ảnh quét', storage.data.imageBytes, 'bg-accent'],
                    ['Khác', storage.data.otherBytes, 'bg-ink-muted'],
                    ...(storage.data.otherFileBytes > 0 ? [['Mẫu báo cáo & ảnh trang GT', storage.data.otherFileBytes, 'bg-line']] : []),
                  ].map(([label, bytes, dot]) => (
                    <div key={label} className="contents">
                      <dt className="flex items-center gap-1.5">
                        <span className={`size-2 rounded-full ${dot}`} aria-hidden="true" /> {label}
                      </dt>
                      <dd className="text-right font-semibold text-ink tabular-nums">{fileSize(bytes)}</dd>
                    </div>
                  ))}
                </dl>
              )}
              <Link
                to="/app/billing"
                className="mt-2 inline-flex min-h-11 items-center font-semibold text-primary hover:underline md:min-h-0"
              >
                Chi tiết / mua thêm
              </Link>
            </CardBody>
          </Card>
        </Reveal>
        <Reveal variant="app">
          <Card
            onDragOver={(e) => e.preventDefault()}
            onDrop={(e) => {
              e.preventDefault()
              if (e.dataTransfer.files.length) uploadFiles([...e.dataTransfer.files])
            }}
          >
            {folderId && (
              <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line px-5 py-3">
                <p className="flex items-center gap-2 text-sm font-semibold">
                  <FolderOpen className="size-4 text-primary" strokeWidth={1.75} />
                  {folders.data?.find((f) => String(f.id) === folderId)?.folderName}
                </p>
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() =>
                    downloadFile(`/teacher/material-folders/${folderId}/zip`, { fallbackName: 'thu-muc.zip' }).catch((e) =>
                      toast.error(e.message),
                    )
                  }
                >
                  <FileArchive className="size-4" strokeWidth={1.5} /> Tải cả thư mục (.zip)
                </Button>
              </div>
            )}
            <div className="grid grid-cols-1 gap-3 border-b border-line px-5 py-3.5 sm:grid-cols-[1fr_14rem]">
              <div className="relative">
                <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-muted" strokeWidth={1.5} />
                <Input
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                  placeholder="Tìm theo tên, mô tả, chữ trong tài liệu…"
                  aria-label="Tìm tài liệu"
                  className="pl-9"
                />
              </div>
              <Select value={tagId} onChange={(e) => setTagId(e.target.value)} aria-label="Lọc theo tag">
                <option value="">Mọi tag</option>
                {tags.data?.map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.tagName} ({t.materialCount})
                  </option>
                ))}
              </Select>
            </div>
            <QueryState query={materials}>
              {(list) =>
                list.length === 0 ? (
                  <EmptyState
                    icon={Library}
                    title={query ? 'Không tìm thấy tài liệu' : 'Chưa có tài liệu'}
                    description="Kéo thả tệp vào đây, bấm Tải lên, hoặc quét tài liệu giấy bằng camera điện thoại."
                  />
                ) : (
                  <ul className="divide-y divide-line">
                    {list.map((m) => {
                      const Icon = m.contentType?.startsWith('image/') ? FileImage : FileText
                      return (
                        <li key={m.id}>
                          <button
                            type="button"
                            onClick={() => setOpen(m.id)}
                            className="flex w-full items-start gap-3 px-5 py-3 text-left hover:bg-app/60"
                          >
                            <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-md bg-primary-soft text-primary">
                              <Icon className="size-5" strokeWidth={1.5} />
                            </span>
                            <span className="min-w-0 flex-1">
                              <span className="block truncate font-medium">{m.title}</span>
                              <span className="block text-xs text-ink-muted">
                                {[m.folderName, m.subjectName, fileSize(m.sizeBytes), date(m.createdAt)].filter(Boolean).join(' · ')}
                              </span>
                              <span className="mt-1 flex flex-wrap gap-1">
                                {m.tags.map((t) => (
                                  <Badge key={t.id} tone="info">
                                    {t.tagName}
                                  </Badge>
                                ))}
                                {m.hasExtractedText && <Badge>Có nội dung chữ</Badge>}
                                {(m.viewCount > 0 || m.downloadCount > 0) && (
                                  <Badge>
                                    <Eye className="size-3" strokeWidth={2} aria-hidden="true" /> {m.viewCount} xem
                                    <Download className="ml-1 size-3" strokeWidth={2} aria-hidden="true" /> {m.downloadCount} tải
                                  </Badge>
                                )}
                                {(m.sharedClasses.length > 0 || m.sharedStudents.length > 0) && (
                                  <Badge tone="success">
                                    <Share2 className="size-3" />{' '}
                                    {[...m.sharedClasses.map((c) => c.name), ...m.sharedStudents.map((s) => s.name)].slice(0, 2).join(', ')}
                                    {m.sharedClasses.length + m.sharedStudents.length > 2 && '…'}
                                  </Badge>
                                )}
                              </span>
                            </span>
                          </button>
                        </li>
                      )
                    })}
                  </ul>
                )
              }
            </QueryState>
          </Card>
        </Reveal>
      </div>
      <ScanModal open={scanning} folderId={folderId} onClose={() => setScanning(false)} />
      <MaterialModal materialId={open} onClose={() => setOpen(null)} />
    </>
  )
}
