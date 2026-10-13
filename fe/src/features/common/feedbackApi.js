import { api } from '../../lib/api.js'

/** Uploads screenshots (PNG/JPG/WebP ≤ 5 MB, at most 3) to the user's own feedback, one request per image. */
export async function uploadFeedbackScreenshots(feedbackId, files) {
  for (const file of files) {
    const form = new FormData()
    form.append('file', file)
    await api.post(`/feedback/${feedbackId}/screenshots`, form)
  }
}
