import { Link } from 'react-router-dom'
import { ArrowUpRight, Search, X } from 'lucide-react'
import BookmarkButton from '../../components/BookmarkButton.jsx'
import { OPPORTUNITY_LEVELS } from '../../components/LevelBadge.jsx'
import { categories, OPPORTUNITY_TYPES } from '../../categories.js'
import Pagination from '../../components/Pagination.jsx'
import { applyUrl, deadline, expired, readable, tileFor } from './art.js'
import useDeadlineClock from './useDeadlineClock.js'

export function Thumbnail({ item, tile = tileFor(item) }) {
  return (
    <span
      className="dh-art"
      aria-hidden="true"
      style={{
        backgroundPosition: ((tile % 4) * 100) / 3 + '% ' + (Math.floor(tile / 4) * 100) / 3 + '%',
      }}
    />
  )
}
export function Actions({ item, now, onSavedChange }) {
  const url = applyUrl(item, now)
  return (
    <div className="dh-actions">
      {url && (
        <a className="dh-action" href={url} target="_blank" rel="noopener noreferrer">
          Apply now <ArrowUpRight size={17} />
        </a>
      )}
      <div className="dh-save">
        <BookmarkButton opportunityId={item.id} onSavedChange={onSavedChange} />
      </div>
    </div>
  )
}
function Filters({ query }) {
  const {
    keywordInput,
    setKeywordInput,
    type,
    level,
    tag,
    includeExpired,
    hasFilters,
    updateParams,
    setSearchParams,
    searchParams,
  } = query
  const filter = (changes) => updateParams({ ...changes, page: '' })
  return (
    <>
      <form
        role="search"
        className="dh-search"
        onSubmit={(e) => {
          e.preventDefault()
          filter({ keyword: keywordInput.trim() })
        }}
      >
        <input
          type="search"
          aria-label="Search opportunities"
          placeholder="Search by title or organisation"
          value={keywordInput}
          onChange={(e) => setKeywordInput(e.target.value)}
        />
        <button aria-label="Search">
          <Search size={22} />
        </button>
      </form>
      <div className="dh-types">
        {['ALL', ...OPPORTUNITY_TYPES].map((t) => (
          <button
            key={t}
            aria-pressed={(type || 'ALL') === t}
            onClick={() => filter({ type: t === 'ALL' ? '' : t })}
          >
            {t === 'ALL' ? 'All opportunities' : categories[t].title}
          </button>
        ))}
      </div>
      <div className="dh-filters">
        <select
          aria-label="Experience level"
          value={level}
          onChange={(e) => filter({ level: e.target.value })}
        >
          <option value="">All levels</option>
          {OPPORTUNITY_LEVELS.map((l) => (
            <option key={l} value={l}>
              {l[0] + l.slice(1).toLowerCase()}
            </option>
          ))}
        </select>
        <input
          aria-label="Filter by tag"
          placeholder="Tag, e.g. Java"
          value={tag}
          onChange={(e) => filter({ tag: e.target.value.trim().toLowerCase() })}
        />
        <label>
          <input
            type="checkbox"
            checked={includeExpired}
            onChange={(e) => filter({ includeExpired: e.target.checked ? 'true' : '' })}
          />
          Show expired
        </label>
        {(hasFilters || includeExpired) && (
          <button
            onClick={() => {
              setKeywordInput('')
              setSearchParams({})
            }}
          >
            <X size={15} /> Clear
          </button>
        )}
        <select
          aria-label="Sort opportunities"
          value={searchParams.get('order') || ''}
          onChange={(e) => updateParams({ order: e.target.value })}
        >
          <option value="">Deadline first</option>
          <option value="title">Title A–Z on this page</option>
          <option value="organization">Organisation A–Z on this page</option>
        </select>
      </div>
    </>
  )
}
export default function Directory({ query, items, onSelect, standalone }) {
  const { result, pageNumber, loading, error, reload, searchParams, updateParams } = query
  const now = useDeadlineClock(items)
  const Heading = standalone ? 'h1' : 'h2'
  return (
    <section className="dh-directory" id="directory" tabIndex={-1} aria-labelledby="directory-title">
      <div className="dh-directory-inner">
        <div className="dh-directory-title">
          <Heading id="directory-title">Opportunities</Heading>
          {!standalone && (
            <Link to={{ pathname: '/browse', search: searchParams.toString() }}>
              Open browse <ArrowUpRight size={17} />
            </Link>
          )}
        </div>
        <Filters query={query} />
        {error ? (
          <p role="alert">
            Couldn’t load opportunities. {error}{' '}
            <button className="dh-link" onClick={reload}>
              Try again
            </button>
          </p>
        ) : loading ? (
          <p role="status">Loading opportunities…</p>
        ) : (
          <>
            {!items.length && (
              <p role="status">No opportunities found. Try clearing the filters or check back later.</p>
            )}
            <div className="dh-results">
              {items.map((item) => (
                <article key={item.id}>
                  <button
                    className="dh-cover"
                    aria-label={'Open details for ' + item.title}
                    onClick={() => onSelect(item.id)}
                  >
                    <Thumbnail item={item} />
                  </button>
                  <div className="dh-meta">
                    <span>{readable(item.type)}</span>
                    <span
                      className={
                        item.daysUntilDeadline != null && !expired(item, now) && item.daysUntilDeadline <= 7
                          ? 'dh-urgent'
                          : ''
                      }
                    >
                      {expired(item, now) ? 'Closed' : item.deadline ? 'Due ' + deadline(item, now) : 'Rolling'}
                    </span>
                  </div>
                  <h3>
                    <button onClick={() => onSelect(item.id)}>{item.title}</button>
                  </h3>
                  {item.organization && <p>{item.organization}</p>}
                  <p className="dh-description">{item.description}</p>
                  <Actions item={item} now={now} />
                </article>
              ))}
            </div>
            <Pagination
              page={pageNumber}
              totalPages={result?.totalPages}
              totalElements={result?.totalElements}
              onPage={(page) => {
                updateParams({ page: String(page) })
                document.getElementById('directory').scrollIntoView()
              }}
            />
          </>
        )}
      </div>
    </section>
  )
}
