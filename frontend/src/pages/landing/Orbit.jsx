import { useEffect, useRef, useState } from 'react'
import { ArrowDown, Move, Orbit as OrbitIcon, Pause, Play } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { categories, primaryTypes } from '../../categories.js'
import { mountOrbit } from './orbit.js'

export default function Orbit({ paused }) {
  const track = useRef(null)
  const [active, setActive] = useState(null)
  const [stopped, setStopped] = useState(false)
  const [sphere, setSphere] = useState(false)
  const navigate = useNavigate()
  const focused = categories[active]
  useEffect(() => mountOrbit(track.current, setSphere), [])
  return (
    <section tabIndex={-1} className="dh-hero" aria-label="Explore opportunities">
      <div className="dh-orbit" ref={track} data-paused={paused || stopped} data-sphere={sphere}>
        <div className="dh-rings" aria-hidden="true">
          <i />
          <i />
          <i />
        </div>
        {primaryTypes.map((type) => {
          const { title, art } = categories[type]
          return (
            <button
              className="dh-satellite"
              key={type}
              aria-label={'Browse ' + title}
              onPointerEnter={(e) => {
                if (e.pointerType === 'mouse') setActive(type)
              }}
              onPointerLeave={() => setActive(null)}
              onFocus={() => setActive(type)}
              onBlur={() => setActive(null)}
              onClick={() => navigate('/browse?type=' + type)}
            >
              <span className="dh-category" aria-hidden="true"
                style={{ backgroundPosition: (art % 2) * 100 + '% ' + Math.floor(art / 2) * 100 / 3 + '%' }}>
                <span className="dh-orbit-label">{title}</span>
              </span>
            </button>
          )
        })}
        <div className="dh-wordmark">
          <h1>
            Developers<em>Hub</em>
          </h1>
          {focused ? (
            <p>
              <strong>{focused.title}</strong>
              <span>Browse opportunities &#8599;</span>
            </p>
          ) : (
            <p>{sphere ? 'Drag to rotate or select a card' : 'Opportunities for student developers'}</p>
          )}
        </div>
      </div>
      <div className="dh-controls">
        <div>
          <button
            aria-label={stopped ? 'Play rotation' : 'Pause rotation'}
            onClick={() => setStopped(!stopped)}
          >
            {stopped ? <Play size={14} /> : <Pause size={14} />}
          </button>
          <button className="dh-mode" aria-pressed={sphere} onClick={() => setSphere(!sphere)}>
            {sphere ? (
              <>
                <OrbitIcon size={16} /> Reset orbit
              </>
            ) : (
              <>
                <Move size={14} /> Drag to explore
              </>
            )}
          </button>
        </div>
        <button
          onClick={() =>
            document.getElementById('directory').scrollIntoView({
              behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches
                ? 'instant'
                : 'smooth',
            })
          }
        >
          Browse all <ArrowDown size={16} />
        </button>
      </div>
    </section>
  )
}
