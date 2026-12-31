import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { BookmarkX } from 'lucide-react'
import { api } from '../api/client.js'
import EmptyState from '../components/EmptyState.jsx'
import { Thumbnail } from './landing/Directory.jsx'
import { readable, deadline, deadlineTime, expired } from './landing/art.js'
import useDeadlineClock from './landing/useDeadlineClock.js'
import OpportunityPreview from './landing/OpportunityPreview.jsx'
import { SkeletonGrid } from '../components/SkeletonCard.jsx'
import { useSaved } from '../saved/SavedContext.jsx'

export default function SavedPage() {
  const [bookmarks, setBookmarks] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(null)
  const { markSaved } = useSaved()
  const visible = (bookmarks ?? []).filter((row) => !row.removed)
  const now = useDeadlineClock(visible)
  const [selection, setSelection] = useState(null)

  async function preview(id) {
    setError(null)
    try {
      setSelection(await api('/opportunities/' + id, { auth: false }))
    } catch (err) {
      setError(err.message)
    }
  }

  const load = useCallback(() => {
    setLoading(true)
    setError(null)
    api('/bookmarks')
      .then(setBookmarks)
      .catch((err) => setError(err.message))
      .finally(() => setLoading(false))
  }, [])

  useEffect(load, [load])

  // Retain the row's sort position if the user saves it again in the open preview.
  function updateRow(id, saved) {
    setBookmarks((rows) =>
      rows.map((row) => row.opportunityId === id ? { ...row, removed: !saved } : row),
    )
  }

  async function remove(opportunityId) {
    try {
      await api(`/bookmarks/${opportunityId}`, { method: 'DELETE' })
    } catch (err) {
      if (err.status !== 404) {
        setError(err.message)
        return
      }
    }
    // Keep the shared saved-state in sync so card toggles stay correct.
    markSaved(opportunityId, false)
    updateRow(opportunityId, false)
  }

  return (
    <section className="pt-10 dh-saved">
      <div className="mb-8">
        <h1>Saved opportunities</h1>
        <p className="mt-1.5 text-slate-400">Sorted by deadline, soonest first.</p>
      </div>

      {error && (
        <p className="mb-6 rounded-xl border border-rose-400/30 bg-rose-500/10 px-4 py-3 text-sm text-rose-300">
          {error}
        </p>
      )}
      {loading && <SkeletonGrid count={3} />}

      {!loading && !error && visible.length === 0 && (
        <EmptyState title="Nothing saved yet">
          <p>
            Tap <strong className="text-amber-300">Save</strong> on any opportunity and it will show up
            here.{' '}
            <Link to="/browse" className="font-semibold text-accent-300 hover:text-accent-400">
              Browse opportunities →
            </Link>
          </p>
        </EmptyState>
      )}

      <div className="dh-results">
        {visible.map((b) => {
          const item = { ...b, id: b.opportunityId }
          const remaining = deadlineTime(item) - now
          return (
            <article key={item.id}>
              <button
                className="dh-cover"
                aria-label={'Open details for ' + item.title}
                onClick={() => preview(item.id)}
              >
                <Thumbnail item={item} />
              </button>
              <div className="dh-meta">
                <span>{readable(item.type)}</span>
                <span className={remaining >= 0 && remaining <= 7 * 86400000 ? 'dh-urgent' : ''}>
                  {expired(item, now) ? 'Closed' : b.deadline ? 'Due ' + deadline(item, now) : 'Rolling'}
                </span>
              </div>
              <h3>
                <button onClick={() => preview(item.id)}>{item.title}</button>
              </h3>
              <p>{item.organization}</p>
              <button onClick={() => remove(item.id)} className="dh-link mt-5 self-start">
                <BookmarkX size={16} /> Remove
              </button>
            </article>
          )
        })}
      </div>
      {selection && (
        <OpportunityPreview
          item={selection}
          onSavedChange={(saved) => updateRow(selection.id, saved)}
          onDismiss={() => setSelection(null)}
        />
      )}
    </section>
  )
}
