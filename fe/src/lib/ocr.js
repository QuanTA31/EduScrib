// Shared OCR helpers (Tesseract.js runs in the browser; the library is only imported dynamically)

export const OCR_MAX_SIDE = 1800
export const OCR_LOAD_ERROR = 'Không nhận dạng được chữ (cần kết nối mạng lần đầu để tải dữ liệu tiếng Việt)'

/** Downscale a photo to keep OCR fast and the PDF small; returns a JPEG data URL with its size. */
export function loadImage(file, maxSide = OCR_MAX_SIDE) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file)
    const img = new Image()
    img.onload = () => {
      const scale = Math.min(1, maxSide / Math.max(img.width, img.height))
      const canvas = document.createElement('canvas')
      canvas.width = Math.round(img.width * scale)
      canvas.height = Math.round(img.height * scale)
      canvas.getContext('2d').drawImage(img, 0, 0, canvas.width, canvas.height)
      URL.revokeObjectURL(url)
      resolve({ dataUrl: canvas.toDataURL('image/jpeg', 0.85), width: canvas.width, height: canvas.height, name: file.name })
    }
    img.onerror = () => {
      URL.revokeObjectURL(url)
      reject(new Error(`Không đọc được ảnh ${file.name}`))
    }
    img.src = url
  })
}

/** Creates a Vietnamese + English Tesseract worker; onProgress receives 0..1 while a page is being recognised. */
export async function createOcrWorker(onProgress) {
  const { createWorker } = await import('tesseract.js')
  // worker + WASM core are self-hosted (copied to public/ocr by scripts/copy-ocr-assets.mjs); language data uses the default CDN
  return createWorker('vie+eng', 1, {
    workerPath: '/ocr/worker.min.js',
    corePath: '/ocr',
    logger: (m) => m.status === 'recognizing text' && onProgress?.(m.progress),
  })
}

/** Recognises text in a data URL or canvas and returns it NFC-normalised (Vietnamese diacritics) and trimmed. */
export async function recognize(worker, source) {
  const { data } = await worker.recognize(source)
  return data.text.normalize('NFC').trim()
}
