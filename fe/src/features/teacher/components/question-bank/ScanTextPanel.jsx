import { useEffect, useRef, useState } from 'react'
import { toast } from 'sonner'
import { Camera, Info, ScanText, Upload } from 'lucide-react'
import Button from '../../../../components/ui/Button.jsx'
import { useExtractDocxText } from '../../api.js'
import { errorMessage } from '../../../../lib/api.js'
import { OCR_LOAD_ERROR, createOcrWorker, loadImage, recognize } from '../../../../lib/ocr.js'
import { PDF_MAX_PAGES, extractPdfText } from '../../../../lib/pdfText.js'

const ACCEPT =
  'image/*,.pdf,application/pdf,.docx,application/vnd.openxmlformats-officedocument.wordprocessingml.document,.txt,text/plain'
const MAX_FILES = 20
const MB = 1024 * 1024
const LIMITS = { image: 20, pdf: 30, docx: 10, txt: 2 } // megabytes
const LEGACY_DOC = 'Định dạng Word cũ (.doc) chưa được hỗ trợ. Hãy mở tệp bằng Word và lưu lại thành .docx.'
const LABEL_BASE = 'inline-flex min-h-11 cursor-pointer items-center justify-center gap-2 rounded-full px-4 text-sm font-semibold md:min-h-10'

/** Classifies a file by extension and MIME type: 'image' | 'pdf' | 'docx' | 'txt' | 'doc' | null (unsupported). */
function kindOf(file) {
  const name = file.name.toLowerCase()
  if (file.type.startsWith('image/')) return 'image'
  if (name.endsWith('.pdf') || file.type === 'application/pdf') return 'pdf'
  if (name.endsWith('.docx')) return 'docx'
  if (name.endsWith('.doc')) return 'doc'
  if (name.endsWith('.txt') || file.type === 'text/plain') return 'txt'
  return null
}

/**
 * Turns photos / PDFs / Word / .txt files into text (OCR runs in the browser) and hands each file's text to `onText`
 * as soon as it is read, in the order the files were chosen. Nothing is stored.
 */
export default function ScanTextPanel({ prominent, onText, onBusyChange }) {
  const extractDocx = useExtractDocxText()
  const [busy, setBusy] = useState(false)
  const [status, setStatus] = useState(null) // { label, fraction }
  const [dragOver, setDragOver] = useState(false)
  const cancelRef = useRef(false)
  const workerRef = useRef(null)
  const innerRef = useRef({ index: 0, total: 1, base: 0, span: 1, label: '' })

  useEffect(() => {
    onBusyChange?.(busy)
  }, [busy, onBusyChange])

  useEffect(
    () => () => {
      cancelRef.current = true
      workerRef.current?.terminate()
    },
    [],
  )

  /** Publishes the overall progress: files done + the fraction of the current one (base + span * inner). */
  const report = (inner, label) => {
    const c = innerRef.current
    if (label) c.label = label
    setStatus({ label: c.label, fraction: Math.min(1, (c.index + c.base + c.span * inner) / c.total) })
  }

  /** Lazily creates one Tesseract worker shared by the whole batch. */
  const getOcrWorker = async () => {
    if (!workerRef.current) {
      try {
        workerRef.current = await createOcrWorker((p) => report(p))
      } catch {
        throw new Error(OCR_LOAD_ERROR)
      }
    }
    return workerRef.current
  }

  /** Reads one file and returns its text. */
  const readFile = async (file, kind, position) => {
    const prefix = `Đang đọc tệp ${position}: ${file.name}`
    innerRef.current = { ...innerRef.current, base: 0, span: 1, label: prefix }
    report(0)
    if (kind === 'image') {
      return recognize(await getOcrWorker(), (await loadImage(file)).dataUrl)
    }
    if (kind === 'pdf') {
      const { text, totalPages, readPages } = await extractPdfText(file, {
        getOcrWorker,
        isCancelled: () => cancelRef.current,
        onProgress: ({ page, pages }) => {
          innerRef.current = { ...innerRef.current, base: (page - 1) / pages, span: 1 / pages }
          report(0, `${prefix} · trang ${page}/${pages}`)
        },
      })
      if (totalPages > readPages && !cancelRef.current) {
        toast.warning(`PDF có ${totalPages} trang, chỉ đọc ${PDF_MAX_PAGES} trang đầu. Hãy tách file để đọc phần còn lại.`)
      }
      return text
    }
    if (kind === 'docx') return (await extractDocx.mutateAsync(file)).text
    return (await file.text()).normalize('NFC')
  }

  /** Validates the chosen files, then reads them one by one and emits the text of each. */
  const handleFiles = async (fileList) => {
    const files = [...fileList]
    if (!files.length) return
    if (files.length > MAX_FILES) {
      toast.error(`Mỗi lần chọn tối đa ${MAX_FILES} tệp`)
      return
    }
    const queue = []
    for (const file of files) {
      const kind = kindOf(file)
      if (kind === 'doc') toast.error(LEGACY_DOC)
      else if (!kind) toast.error(`Không hỗ trợ tệp ${file.name} (chỉ ảnh, PDF, Word .docx, .txt)`)
      else if (file.size > LIMITS[kind] * MB) toast.error(`${file.name} quá lớn (tối đa ${LIMITS[kind]} MB)`)
      else queue.push({ file, kind })
    }
    if (!queue.length) return
    cancelRef.current = false
    setBusy(true)
    let done = 0
    try {
      for (let i = 0; i < queue.length; i++) {
        if (cancelRef.current) break
        const { file, kind } = queue[i]
        innerRef.current = { index: i, total: queue.length, base: 0, span: 1, label: '' }
        try {
          const text = (await readFile(file, kind, `${i + 1}/${queue.length}`)).trim()
          if (cancelRef.current) break
          if (text) {
            onText(text)
            done++
          } else {
            toast.warning(`Không tìm thấy chữ trong ${file.name}`)
          }
        } catch (e) {
          if (cancelRef.current) break
          toast.error(errorMessage(e, e.message))
        }
      }
      if (done) toast.success('Đã điền chữ nhận dạng vào ô nội dung — hãy đọc lại trước khi Phân tích')
    } finally {
      try {
        await workerRef.current?.terminate()
      } catch {
        // the worker may already be terminated by "Dừng"
      }
      workerRef.current = null
      setBusy(false)
      setStatus(null)
    }
  }

  /** Stops the batch: files already fully read keep their text, the file in progress is dropped (the worker is terminated). */
  const stop = () => {
    cancelRef.current = true
    workerRef.current?.terminate()
  }

  const pick = (e) => {
    handleFiles(e.target.files)
    e.target.value = ''
  }
  const disabledClass = busy ? 'pointer-events-none opacity-50' : ''

  const buttons = (
    <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:justify-center">
      <label className={`${LABEL_BASE} bg-primary text-white hover:bg-primary-hover md:hidden ${disabledClass}`} aria-disabled={busy}>
        <Camera className="size-4" strokeWidth={2} /> Chụp ảnh
        <input type="file" accept="image/*" capture="environment" multiple className="sr-only" disabled={busy} onChange={pick} />
      </label>
      <label
        className={`${LABEL_BASE} border border-line bg-paper text-ink hover:border-primary md:border-transparent md:bg-primary md:text-white md:hover:bg-primary-hover ${disabledClass}`}
        aria-disabled={busy}
      >
        <Upload className="size-4" strokeWidth={2} /> Chọn ảnh / PDF / Word
        <input type="file" accept={ACCEPT} multiple className="sr-only" disabled={busy} onChange={pick} />
      </label>
      {busy && (
        <Button variant="secondary" onClick={stop}>
          Dừng
        </Button>
      )}
    </div>
  )

  const progress = status && (
    <div className="flex flex-col gap-2">
      <div
        className="h-2 overflow-hidden rounded-full bg-app"
        role="progressbar"
        aria-valuenow={Math.round(status.fraction * 100)}
        aria-valuemin={0}
        aria-valuemax={100}
      >
        <div className="h-full bg-primary transition-all" style={{ width: `${Math.round(status.fraction * 100)}%` }} />
      </div>
      <p className="text-sm text-ink-muted" aria-live="polite">
        {status.label}
      </p>
    </div>
  )

  const hint = (
    <p className="flex items-start gap-1.5 text-xs text-ink-muted">
      <Info className="mt-0.5 size-3.5 shrink-0" strokeWidth={2} />
      Chữ viết tay, công thức toán và ảnh trong file Word thường không đọc được hoặc đọc sai — hãy kiểm tra lại văn bản. Lần đầu quét ảnh cần
      mạng để tải dữ liệu tiếng Việt.
    </p>
  )

  if (prominent || busy) {
    return (
      <div
        className={`flex flex-col gap-4 rounded-2xl border-2 border-dashed p-6 text-center ${dragOver ? 'border-primary' : 'border-line'} bg-app`}
        onDragOver={(e) => {
          e.preventDefault()
          if (!busy) setDragOver(true)
        }}
        onDragLeave={() => setDragOver(false)}
        onDrop={(e) => {
          e.preventDefault()
          setDragOver(false)
          if (!busy) handleFiles(e.dataTransfer.files)
        }}
      >
        <ScanText className="mx-auto size-8 text-primary" strokeWidth={1.75} />
        <div>
          <p className="font-semibold">Chọn ảnh, PDF hoặc Word</p>
          <p className="mt-1 text-sm text-ink-muted">Ảnh chụp đề, PDF, Word .docx, .txt — chọn nhiều tệp, chữ sẽ được nối theo thứ tự.</p>
        </div>
        {buttons}
        {progress}
        <div className="text-left">{hint}</div>
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
        <span className="text-sm text-ink-muted">Hoặc quét ảnh / file:</span>
        {buttons}
      </div>
      {progress}
      {hint}
    </div>
  )
}
