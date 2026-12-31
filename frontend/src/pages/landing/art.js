import { formatDateTime } from '../../components/DeadlineChip.jsx'
import { categories } from '../../categories.js'
export const tileFor = (item) => {
  const choices = categories[item.type]?.tiles ?? [12]
  const seed = Array.from(String(item.id)).reduce((n, c) => (n * 31 + c.charCodeAt(0)) | 0, 0)
  return choices[Math.abs(seed) % choices.length]
}
export const readable = (value) => categories[value]?.label ?? value?.replaceAll('_', ' ').toLowerCase()
export const expired = (item) => item.daysUntilDeadline != null && item.daysUntilDeadline < 0
export const deadline = (item) => (expired(item) ? 'Closed' : formatDateTime(item.deadline) || 'Rolling')
export function applyUrl(item) {
  try {
    const url = new URL(item.url)
    if (!expired(item) && ['https:', 'http:'].includes(url.protocol)) return url.href
  } catch {
    /* Entries without a usable application link still have details. */
  }
  return null
}
