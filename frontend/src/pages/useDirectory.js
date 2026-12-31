import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { api } from '../api/client.js'

export default function useDirectory() {
  const [searchParams, setSearchParams] = useSearchParams()
  const keyword = searchParams.get('keyword') || ''
  const type = searchParams.get('type') || ''
  const level = searchParams.get('level') || ''
  const tag = searchParams.get('tag') || ''
  const includeExpired = searchParams.get('includeExpired') === 'true'
  const page = Math.max(0, parseInt(searchParams.get('page') || '0', 10) || 0)

  const [attempt, retry] = useState(0)
  const [keywordInput, setKeywordInput] = useState(keyword)
  const [result, setResult] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(null)

  function updateParams(changes) {
    const next = new URLSearchParams(searchParams)
    for (const [key, value] of Object.entries(changes)) {
      if (value) {
        next.set(key, value)
      } else {
        next.delete(key)
      }
    }
    setSearchParams(next)
  }

  useEffect(() => setKeywordInput(keyword), [keyword])

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setError(null)
    const params = new URLSearchParams({ page: String(page), size: '9' })
    if (keyword) params.set('keyword', keyword)
    if (type) params.set('type', type)
    if (level) params.set('level', level)
    if (tag) params.set('tag', tag)
    if (includeExpired) params.set('includeExpired', 'true')
    api(`/opportunities?${params.toString()}`, { auth: false })
      .then((data) => {
        if (!cancelled) setResult(data)
      })
      .catch((err) => {
        if (!cancelled) setError(err.message)
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [page, keyword, type, level, tag, includeExpired, attempt])

  const content = result?.content || []
  const pageNumber = result ? (result.page ?? result.number ?? 0) : 0
  const hasFilters = keyword || type || level || tag

  return {
    keywordInput,
    setKeywordInput,
    type,
    level,
    tag,
    includeExpired,
    updateParams,
    setSearchParams,
    content,
    pageNumber,
    hasFilters,
    loading,
    error,
    result,
    reload: () => retry((n) => n + 1),
    searchParams,
  }
}
