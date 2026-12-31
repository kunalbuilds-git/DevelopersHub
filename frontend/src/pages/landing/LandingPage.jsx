import { useLayoutEffect, useState } from 'react'
import { useLocation } from 'react-router-dom'
import useDirectory from '../useDirectory.js'
import Directory from './Directory.jsx'
import OpportunityPreview from './OpportunityPreview.jsx'
import Orbit from './Orbit.jsx'
import './landing.css'

export default function LandingPage({ browseOnly = false }) {
  const query = useDirectory()
  const { hash } = useLocation()
  const [selected, select] = useState(null)
  const order = query.searchParams.get('order')
  const items = query.content.filter((item) => item?.id != null && item.title)
  if (order === 'title' || order === 'organization') {
    items.sort((a, b) => (a[order] || '').localeCompare(b[order] || ''))
  }
  const current = items.find((item) => item.id === selected)

  function browse() {
    const section = document.getElementById('directory')
    section.focus({ preventScroll: true })
    section.scrollIntoView?.({ behavior: 'instant' })
  }

  useLayoutEffect(() => {
    if (hash === '#directory') browse()
    else window.scrollTo(0, 0)
  }, [hash, browseOnly])

  return (
    <div className="dh-home">
      {!browseOnly && <Orbit paused={!!current} />}
      <Directory query={query} items={items} onSelect={select} standalone={browseOnly} />
      {current && <OpportunityPreview item={current} onDismiss={() => select(null)} />}
    </div>
  )
}
