import { api, errorMessage } from './api.js'

function fileNameFrom(disposition, fallback) {
  const utf8 = /filename\*=UTF-8''([^;]+)/i.exec(disposition ?? '')
  if (utf8) return decodeURIComponent(utf8[1])
  const plain = /filename="?([^";]+)"?/i.exec(disposition ?? '')
  return plain ? plain[1] : fallback
}

/** Error bodies of blob requests are blobs too: turn them back into the ProblemDetail message. */
async function blobError(error) {
  const data = error?.response?.data
  if (data instanceof Blob) {
    try {
      error.response.data = JSON.parse(await data.text())
    } catch {
      // not JSON: keep the generic message
    }
  }
  return new Error(errorMessage(error, 'Không tải được tệp'))
}

const PREVIEWABLE_TYPES = ['image/png', 'image/jpeg', 'image/gif', 'image/webp', 'application/pdf']

/** True when a content type is safe to show in a browser tab (images and PDF only; never SVG/HTML). */
export function isPreviewable(contentType) {
  return PREVIEWABLE_TYPES.includes((contentType ?? '').split(';')[0].trim().toLowerCase())
}

/**
 * Downloads an authenticated file. `open`: show it in a new tab (PDF, images) instead of saving.
 * The tab is opened before the request so pop-up blockers allow it.
 */
export async function downloadFile(url, { open = false, fallbackName = 'tai-lieu', params } = {}) {
  const tab = open ? window.open('', '_blank') : null
  if (tab) tab.opener = null
  try {
    const response = await api.get(url, { responseType: 'blob', params })
    // Only whitelisted types are opened in a tab (re-wrapped with the vetted type); everything else is saved as a file
    const safeType = (response.data.type ?? '').split(';')[0].trim().toLowerCase()
    const canOpen = tab && isPreviewable(safeType)
    const blobUrl = URL.createObjectURL(canOpen ? new Blob([response.data], { type: safeType }) : response.data)
    if (canOpen) {
      tab.location.href = blobUrl
    } else {
      tab?.close()
      const link = document.createElement('a')
      link.href = blobUrl
      link.download = fileNameFrom(response.headers['content-disposition'], fallbackName)
      document.body.appendChild(link)
      link.click()
      link.remove()
    }
    setTimeout(() => URL.revokeObjectURL(blobUrl), 60_000)
  } catch (error) {
    tab?.close()
    throw await blobError(error)
  }
}
