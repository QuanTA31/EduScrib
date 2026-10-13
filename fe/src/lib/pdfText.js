// Reads the text of a PDF in the browser: pages with a text layer use it, scanned pages are rendered and OCR-ed.
// pdfjs-dist is only imported dynamically.
import { recognize } from './ocr.js'

export const PDF_MAX_PAGES = 30

const MAX_RENDER_SIDE = 2000
const MAX_RENDER_SCALE = 3
let workerReady = false

/** Loads pdf.js and points it at its bundled worker (Vite resolves the `?url` import to a hashed asset). */
async function loadPdfjs() {
  const pdfjs = await import('pdfjs-dist')
  if (!workerReady) {
    const { default: workerUrl } = await import('pdfjs-dist/build/pdf.worker.min.mjs?url')
    pdfjs.GlobalWorkerOptions.workerSrc = workerUrl
    workerReady = true
  }
  return pdfjs
}

/**
 * Joins pdf.js text items into lines: new line when the baseline moves or the item ends a line, a blank line for large
 * vertical gaps (so the question parser can split questions) and a space between items that are visibly apart.
 */
export function textFromItems(items) {
  const lines = []
  let current = ''
  let lastX = 0
  let lastY = null
  let lastWidth = 0
  let lastHasEol = false
  for (const item of items) {
    if (typeof item.str !== 'string') continue
    const x = item.transform[4]
    const y = item.transform[5]
    const h = Math.abs(item.transform[3]) || item.height || 10
    if (lastY !== null && (lastHasEol || Math.abs(y - lastY) > h * 0.5)) {
      lines.push(current)
      if (Math.abs(y - lastY) > h * 1.8) lines.push('')
      current = ''
    } else if (lastY !== null && x - (lastX + lastWidth) > h * 0.25 && !/\s$/.test(current) && !/^\s/.test(item.str)) {
      current += ' '
    }
    current += item.str
    lastX = x
    lastY = y
    lastWidth = item.width || 0
    lastHasEol = !!item.hasEOL
  }
  if (current) lines.push(current)
  return lines
    .map((l) => l.normalize('NFC').replace(/\s+$/, ''))
    .join('\n')
    .trim()
}

/** True when a page's text layer holds real text (enough characters, few control/replacement characters). */
function isMeaningful(text) {
  const compact = text.replace(/\s/g, '')
  if (compact.length < 20) return false
  let junk = 0
  for (const ch of compact) {
    const code = ch.charCodeAt(0)
    if (code === 0xfffd || code < 9) junk++
  }
  return junk / compact.length < 0.3
}

/** Renders a page to a canvas and OCRs it with the shared worker. */
async function ocrPage(page, getOcrWorker) {
  const base = page.getViewport({ scale: 1 })
  const scale = Math.min(MAX_RENDER_SCALE, MAX_RENDER_SIDE / Math.max(base.width, base.height))
  const viewport = page.getViewport({ scale })
  const canvas = document.createElement('canvas')
  canvas.width = Math.ceil(viewport.width)
  canvas.height = Math.ceil(viewport.height)
  try {
    await page.render({ canvas, canvasContext: canvas.getContext('2d'), viewport }).promise
    return await recognize(await getOcrWorker(), canvas)
  } finally {
    canvas.width = 0
    canvas.height = 0
  }
}

/**
 * Extracts the text of a PDF (first 30 pages). getOcrWorker lazily returns a shared Tesseract worker; onProgress gets
 * `{ page, pages, fraction }` (fraction 0..1 within the file); isCancelled stops between pages.
 */
export async function extractPdfText(file, { getOcrWorker, onProgress, isCancelled }) {
  const pdfjs = await loadPdfjs()
  let pdf
  try {
    pdf = await pdfjs.getDocument({ data: new Uint8Array(await file.arrayBuffer()) }).promise
  } catch (e) {
    if (e?.name === 'PasswordException') {
      throw new Error(`PDF ${file.name} có mật khẩu, hãy bỏ mật khẩu rồi thử lại`, { cause: e })
    }
    throw new Error(`Không đọc được PDF ${file.name}`, { cause: e })
  }
  try {
    const totalPages = pdf.numPages
    const pages = Math.min(totalPages, PDF_MAX_PAGES)
    const parts = []
    let readPages = 0
    for (let i = 1; i <= pages; i++) {
      if (isCancelled()) break
      onProgress?.({ page: i, pages, fraction: (i - 1) / pages })
      const page = await pdf.getPage(i)
      try {
        let pageText = textFromItems((await page.getTextContent()).items)
        if (!isMeaningful(pageText)) {
          pageText = await ocrPage(page, getOcrWorker)
        }
        if (pageText) parts.push(pageText)
        readPages = i
      } finally {
        page.cleanup()
      }
    }
    return { text: parts.join('\n\n'), totalPages, readPages }
  } finally {
    await pdf.destroy()
  }
}
