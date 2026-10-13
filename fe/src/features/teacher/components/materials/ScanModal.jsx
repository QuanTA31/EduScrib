import { useEffect, useRef, useState } from 'react'
import { toast } from 'sonner'
import { Camera, ScanText, Trash2, Upload } from 'lucide-react'
import Modal from '../../../../components/ui/Modal.jsx'
import Button from '../../../../components/ui/Button.jsx'
import { Field, Input, Textarea } from '../../../../components/ui/Field.jsx'
import { useUploadMaterial } from '../../api.js'
import { errorMessage } from '../../../../lib/api.js'
import { loadImage, createOcrWorker, recognize, OCR_LOAD_ERROR } from '../../../../lib/ocr.js'

/** jsPDF: one A4 page per photo, fitted with a small margin. */
async function toPdf(pages) {
  const { jsPDF } = await import('jspdf')
  const doc = new jsPDF({ unit: 'mm', format: 'a4' })
  pages.forEach((page, i) => {
    if (i > 0) doc.addPage()
    const maxW = 200
    const maxH = 287
    const ratio = Math.min(maxW / page.width, maxH / page.height)
    const w = page.width * ratio
    const h = page.height * ratio
    doc.addImage(page.dataUrl, 'JPEG', (210 - w) / 2, (297 - h) / 2, w, h)
  })
  return doc.output('blob')
}

/**
 * Scan paper documents: photos (camera on phones) → Vietnamese/English text with Tesseract.js in the browser
 * (no paid AI, nothing leaves the device except the final PDF) → one PDF uploaded with the recognised text.
 */
function ScanDialog({ folderId, onClose }) {
  const upload = useUploadMaterial()
  const workerRef = useRef(null)
  const [pages, setPages] = useState([])
  const [title, setTitle] = useState('')
  const [text, setText] = useState('')
  const [progress, setProgress] = useState(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => () => void workerRef.current?.terminate(), [])

  const addFiles = async (files) => {
    try {
      const loaded = await Promise.all([...files].filter((f) => f.type.startsWith('image/')).map(loadImage))
      setPages((p) => [...p, ...loaded])
      if (!title && loaded[0]) setTitle(loaded[0].name.replace(/\.[^.]+$/, ''))
    } catch (e) {
      toast.error(e.message)
    }
  }

  const recognise = async () => {
    setBusy(true)
    setProgress(0)
    try {
      try {
        workerRef.current = await createOcrWorker((p) => setProgress((prev) => Math.max(prev ?? 0, p)))
      } catch (e) {
        throw new Error(OCR_LOAD_ERROR, { cause: e })
      }
      const parts = []
      for (let i = 0; i < pages.length; i++) {
        setProgress(i / pages.length)
        parts.push(await recognize(workerRef.current, pages[i].dataUrl))
      }
      setText(parts.join('\n\n— Trang tiếp —\n\n'))
      toast.success('Đã nhận dạng chữ, bạn có thể sửa lại trước khi lưu')
    } catch (e) {
      toast.error(e.message === OCR_LOAD_ERROR ? OCR_LOAD_ERROR : 'Không nhận dạng được chữ trong ảnh')
    } finally {
      try {
        await workerRef.current?.terminate()
        workerRef.current = null
      } catch {
        // already terminated
      }
      setBusy(false)
      setProgress(null)
    }
  }

  const save = async () => {
    setBusy(true)
    try {
      const blob = await toPdf(pages)
      const form = new FormData()
      form.append('file', new File([blob], `${title || 'tai-lieu-quet'}.pdf`, { type: 'application/pdf' }))
      form.append('title', title || 'Tài liệu quét')
      if (text.trim()) form.append('extractedText', text)
      if (folderId) form.append('folderId', folderId)
      await upload.mutateAsync(form)
      toast.success('Đã lưu tài liệu quét')
      onClose()
    } catch (e) {
      toast.error(errorMessage(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal
      open
      onClose={onClose}
      size="lg"
      title="Quét tài liệu"
      subtitle="Chụp hoặc chọn ảnh các trang giấy; chữ được nhận dạng ngay trên máy của bạn để tìm kiếm sau này."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button variant="solid" onClick={save} disabled={!pages.length || busy}>
            <Upload className="size-4" strokeWidth={1.5} /> Lưu thành PDF
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        <div className="flex flex-col gap-2 sm:flex-row">
          <label className="inline-flex min-h-11 cursor-pointer items-center justify-center gap-2 rounded-md bg-primary px-4 text-sm font-medium text-white hover:bg-primary-hover md:min-h-9">
            <Camera className="size-4" strokeWidth={1.5} /> Chụp / chọn ảnh
            <input
              type="file"
              accept="image/*"
              capture="environment"
              multiple
              className="sr-only"
              onChange={(e) => (addFiles(e.target.files), (e.target.value = ''))}
            />
          </label>
          <Button variant="secondary" onClick={recognise} disabled={!pages.length || busy}>
            <ScanText className="size-4" strokeWidth={1.5} /> Nhận dạng chữ
          </Button>
        </div>
        {progress != null && (
          <div
            className="h-2 overflow-hidden rounded-full bg-app"
            role="progressbar"
            aria-valuenow={Math.round(progress * 100)}
            aria-valuemin={0}
            aria-valuemax={100}
          >
            <div className="h-full bg-primary transition-all" style={{ width: `${Math.round(progress * 100)}%` }} />
          </div>
        )}
        {pages.length > 0 ? (
          <ul className="grid grid-cols-3 gap-2 sm:grid-cols-5">
            {pages.map((p, i) => (
              <li key={i} className="relative overflow-hidden rounded-md border border-line">
                <img src={p.dataUrl} alt={`Trang ${i + 1}`} className="aspect-[3/4] w-full object-cover" />
                <span className="absolute top-1 left-1 rounded bg-ink/70 px-1.5 text-xs text-white">{i + 1}</span>
                <button
                  type="button"
                  aria-label={`Bỏ trang ${i + 1}`}
                  onClick={() => setPages((list) => list.filter((_, j) => j !== i))}
                  className="absolute top-1 right-1 inline-flex size-8 items-center justify-center rounded bg-paper/90 text-danger"
                >
                  <Trash2 className="size-4" strokeWidth={1.5} />
                </button>
              </li>
            ))}
          </ul>
        ) : (
          <p className="rounded-md border border-dashed border-line p-6 text-center text-sm text-ink-muted">Chưa có trang nào.</p>
        )}
        <Field label="Tên tài liệu">
          {(id) => <Input id={id} value={title} maxLength={200} onChange={(e) => setTitle(e.target.value)} />}
        </Field>
        <Field label="Chữ nhận dạng được" hint="Sửa lỗi nhận dạng nếu cần; nội dung này dùng để tìm kiếm tài liệu">
          {(id) => <Textarea id={id} rows={6} value={text} onChange={(e) => setText(e.target.value)} />}
        </Field>
      </div>
    </Modal>
  )
}

export default function ScanModal({ open, folderId, onClose }) {
  if (!open) return null
  return <ScanDialog folderId={folderId} onClose={onClose} />
}
