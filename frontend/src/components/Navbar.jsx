import { useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { ArrowUpRight, Ellipsis, X } from 'lucide-react'
import { useAuth } from '../auth/AuthContext.jsx'
import { useSaved } from '../saved/SavedContext.jsx'

const links = [
  ['/', 'Explore'],
  ['/browse', 'Opportunities'],
  ['/saved', 'Saved'],
  ['/about', 'About'],
]

export default function Navbar() {
  const { isLoggedIn, isAdmin, logout } = useAuth()
  const { savedIds } = useSaved()
  const { pathname } = useLocation()
  const [open, setOpen] = useState(false)
  const [below, setBelow] = useState(false)
  const dock = useRef(null)
  const toggle = useRef(null)
  useEffect(() => {
    const hero = document.querySelector('.dh-hero')
    if (!hero) return
    function scroll() {
      setBelow(hero.getBoundingClientRect().bottom < window.innerHeight / 2)
    }
    scroll()
    window.addEventListener('scroll', scroll)
    return () => window.removeEventListener('scroll', scroll)
  }, [pathname])
  useEffect(() => {
    if (!open) return
    function close(e) {
      if (e.key === 'Escape') {
        setOpen(false)
        toggle.current.focus()
      } else if (!dock.current.contains(e.target)) setOpen(false)
    }
    document.addEventListener('pointerdown', close)
    document.addEventListener('keydown', close)
    return () => {
      document.removeEventListener('pointerdown', close)
      document.removeEventListener('keydown', close)
    }
  }, [open])
  const current = pathname === '/' && below ? '/browse' : pathname
  return (
    <>
      <header className="dh-top">
        <Link to="/" aria-label="DevelopersHub home" onClick={() => window.scrollTo(0, 0)}>
          <svg width="39" height="29" viewBox="0 0 42 30" fill="currentColor" aria-hidden="true">
            <path
              fillRule="evenodd"
              d="M8 2h8a10 10 0 0 1 10 13Q22 28 10 28H0zm4 6-4 14h3q6 0 8-7 2-7-4-7z"
            />
            <path d="M29 2h6l-3 10h3l3-10h4l-7 26h-5l3-10h-3l-3 10h-6z" />
          </svg>
        </Link>
        {isLoggedIn ? (
          <button onClick={logout}>Log out</button>
        ) : (
          <Link to="/login">
            Log in <ArrowUpRight size={16} />
          </Link>
        )}
      </header>
      <nav
        className="dh-dock"
        ref={dock}
        aria-label="Main"
        onClick={(e) => {
          if (e.target.closest('a')) setOpen(false)
        }}
      >
        {links.map(([to, label], i) => (
          <Link
            key={to}
            to={to}
            aria-current={current === to ? 'page' : undefined}
            onClick={(e) => {
              if (pathname === '/' && i < 2 && !e.metaKey && !e.ctrlKey && !e.shiftKey) {
                e.preventDefault()
                const target = document.querySelector(i === 0 ? '.dh-hero' : '#directory')
                target.focus({ preventScroll: true })
                target.scrollIntoView({
                  behavior: matchMedia('(prefers-reduced-motion: reduce)').matches
                    ? 'instant'
                    : 'smooth',
                })
              }
            }}
          >
            {label}
            <sup aria-hidden="true">{i === 2 && savedIds.size ? '(' + savedIds.size + ')' : i + 1}</sup>
          </Link>
        ))}
        <button aria-label="Menu" ref={toggle} aria-expanded={open} onClick={() => setOpen(!open)}>
          {open ? <X size={18} /> : <Ellipsis size={19} />}
        </button>
        {open && (
          <div className="dh-more">
            {!isLoggedIn && <Link to="/register">Create account</Link>}
            <Link to="/submit">Submit opportunity</Link>
            {isLoggedIn && <Link to="/my-submissions">My submissions</Link>}
            {isAdmin && <Link to="/review">Review</Link>}
            <a
              href="https://github.com/kunalbuilds-git/DevelopersHub"
              target="_blank"
              rel="noopener noreferrer"
            >
              GitHub <ArrowUpRight size={16} />
            </a>
          </div>
        )}
      </nav>
    </>
  )
}
