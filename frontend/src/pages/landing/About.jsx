import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { ArrowUpRight } from 'lucide-react'

export default function About() {
  const host = useRef(null)
  const [fallback, setFallback] = useState(false)
  useEffect(() => {
    let disposed = false,
      cleanup
    import('./robot.js')
      .then(({ mountRobot }) => {
        if (!disposed) cleanup = mountRobot(host.current, () => setFallback(true))
      })
      .catch(() => {
        if (!disposed) setFallback(true)
      })
    return () => {
      disposed = true
      cleanup?.()
    }
  }, [])
  return (
    <section className="dh-about">
      <div ref={host}>{fallback && <span aria-hidden="true">✳</span>}</div>
      <h1>
        About <em>DevelopersHub</em>
      </h1>
      <p>
        Find your first hackathon, internship or open-source program. Save the ones you like and see
        which deadlines are coming up first.
      </p>
      <p>
        Know an opportunity other students should see? Submit it for review or help build DevelopersHub
        on GitHub.
      </p>
      <div>
        <Link to="/submit">
          Submit opportunity <ArrowUpRight size={16} />
        </Link>
        <a
          href="https://github.com/kunalbuilds-git/DevelopersHub"
          target="_blank"
          rel="noopener noreferrer"
        >
          GitHub <ArrowUpRight size={16} />
        </a>
      </div>
    </section>
  )
}
