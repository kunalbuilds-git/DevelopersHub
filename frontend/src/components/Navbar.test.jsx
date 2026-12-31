import { describe, it, expect, vi, afterEach } from 'vitest'
import { render, screen, fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import Navbar from './Navbar.jsx'
import { useAuth } from '../auth/AuthContext.jsx'

vi.mock('../auth/AuthContext.jsx', () => ({ useAuth: vi.fn() }))
vi.mock('../saved/SavedContext.jsx', () => ({ useSaved: () => ({ savedIds: new Set([2, 3]) }) }))
afterEach(() => vi.unstubAllGlobals())

function setup(auth, page = '/') {
  useAuth.mockReturnValue(auth)
  render(
    <MemoryRouter initialEntries={[page]}>
      <Navbar />
      <section className="dh-hero" tabIndex={-1} />
      <section id="directory" tabIndex={-1} />
    </MemoryRouter>,
  )
  return userEvent.setup()
}

describe('Main navigation', () => {
  it('lets guests open the menu, dismiss it and reach registration', async () => {
    const user = setup({ isLoggedIn: false })
    const toggle = screen.getByRole('button', { name: 'Menu' })
    await user.click(toggle)
    expect(screen.queryByText('Review')).not.toBeInTheDocument()
    expect(screen.getByText('Create account')).toHaveAttribute('href', '/register')
    await user.keyboard('{Escape}')
    expect(toggle).toHaveFocus()
    expect(toggle).toHaveAttribute('aria-expanded', 'false')
    await user.click(toggle)
    await user.click(document.body)
    expect(screen.queryByText('Create account')).not.toBeInTheDocument()
    await user.click(toggle)
    await user.click(screen.getByText('Create account'))
    expect(toggle).toHaveAttribute('aria-expanded', 'false')
  })
  it('exposes review to administrators and supports logout', async () => {
    const logout = vi.fn()
    const user = setup({ isLoggedIn: true, isAdmin: true, logout }, '/saved')
    await user.click(screen.getByRole('button', { name: 'Menu' }))
    expect(screen.getByText('Review')).toHaveAttribute('href', '/review')
    expect(screen.getByText('My submissions')).toHaveAttribute('href', '/my-submissions')
    expect(screen.getByRole('link', { name: 'Saved' })).toHaveAttribute('aria-current', 'page')
    await user.click(screen.getByText('Log out'))
    expect(logout).toHaveBeenCalledOnce()
  })
  it('moves between landing sections and respects reduced motion', async () => {
    vi.stubGlobal('matchMedia', () => ({ matches: true }))
    const user = setup({ isLoggedIn: true, isAdmin: false })
    const section = document.getElementById('directory')
    section.scrollIntoView = vi.fn()
    await user.click(screen.getByRole('link', { name: 'Opportunities' }))
    expect(section.scrollIntoView).toHaveBeenCalledWith({ behavior: 'instant' })
    expect(section).toHaveFocus()
    fireEvent.scroll(window)
    expect(screen.getByRole('link', { name: 'Opportunities' })).toHaveAttribute('aria-current', 'page')
    await user.click(screen.getByRole('button', { name: 'Menu' }))
    expect(screen.queryByText('Review')).not.toBeInTheDocument()
  })
})
