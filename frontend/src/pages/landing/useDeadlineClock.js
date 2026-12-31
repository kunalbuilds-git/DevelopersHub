import { useEffect, useState } from 'react'
import { deadlineTime } from './art.js'

// Refresh open cards and dialogs just after the next deadline, even without user input.
export default function useDeadlineClock(items) {
  const [now, setNow] = useState(Date.now)
  const next = items.reduce((nearest, item) => {
    const time = deadlineTime(item)
    return time >= now && time < nearest ? time : nearest
  }, Infinity)

  useEffect(() => {
    if (!Number.isFinite(next)) return
    const refresh = () => setNow(Date.now())
    const timer = setTimeout(refresh, Math.min(next - Date.now() + 1, 2_147_483_647))
    document.addEventListener('visibilitychange', refresh)
    return () => {
      clearTimeout(timer)
      document.removeEventListener('visibilitychange', refresh)
    }
  }, [next, now])

  return now
}
