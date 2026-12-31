import { useLayoutEffect, useRef, useState } from 'react'
import { X } from 'lucide-react'
import { formatDateTime } from '../../components/DeadlineChip.jsx'
import { expired, readable } from './art.js'
import { Actions, Thumbnail } from './Directory.jsx'
import useDeadlineClock from './useDeadlineClock.js'

export default function OpportunityPreview({ item, onDismiss, onSavedChange }) {
  const now = useDeadlineClock([item])
  const dialog = useRef(null)
  const [expanded, expand] = useState(false)
  useLayoutEffect(() => {
    const node = dialog.current,
      previous = document.activeElement
    node.showModal()
    node.querySelector('.dh-close').focus({ preventScroll: true })
    return () => {
      node.close()
      previous?.focus({ preventScroll: true })
    }
  }, [])
  return (
    <dialog
      ref={dialog}
      className="dh-preview"
      aria-labelledby="preview-title"
      onCancel={(e) => {
        e.preventDefault()
        onDismiss()
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onDismiss()
      }}
    >
      <div className="dh-panel">
        <button className="dh-close" aria-label="Close preview" onClick={onDismiss}>
          <X />
        </button>
        <Thumbnail item={item} />
        <div className="dh-meta">
          {readable(item.type)} {item.level && item.level !== 'ANY' && ' / ' + readable(item.level)}
        </div>
        <h2 id="preview-title">{item.title}</h2>
        {item.organization && <p className="dh-org">{item.organization}</p>}
        <p className="dh-deadline">
          {expired(item, now) ? 'Closed' : item.deadline ? 'Apply by' : 'Rolling deadline'}{' '}
          {formatDateTime(item.deadlineInstant ?? item.deadline)}
        </p>
        {item.description && (
          <>
            <p id="description">
              {expanded || item.description.length <= 100
                ? item.description
                : item.description.slice(0, 100) + '…'}
            </p>
            {item.description.length > 100 && (
              <button
                className="dh-link"
                aria-expanded={expanded}
                aria-controls="description"
                onClick={() => expand(!expanded)}
              >
                {expanded ? 'Show less' : 'View details'}
              </button>
            )}
          </>
        )}
        {!!item.tags?.length && (
          <p className="dh-tags">{item.tags.map((t) => '#' + t.name).join('  ')}</p>
        )}
        <Actions item={item} now={now} onSavedChange={onSavedChange} />
        <button className="dh-link dh-return" onClick={onDismiss}>
          Back to opportunities
        </button>
      </div>
    </dialog>
  )
}
