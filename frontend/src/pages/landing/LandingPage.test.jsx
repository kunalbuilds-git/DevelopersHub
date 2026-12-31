import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Routes, Route } from 'react-router-dom'
import { AuthProvider } from '../../auth/AuthContext.jsx'
import { SavedProvider } from '../../saved/SavedContext.jsx'
import { api } from '../../api/client.js'
import LandingPage from './LandingPage.jsx'
import { applyUrl, deadline, tileFor } from './art.js'

vi.mock('../../api/client.js', () => ({ api: vi.fn(), getStoredAuth: () => ({ token: 'test' }) }))
const item = {
  id: 47,
  type: 'EVENT',
  title: 'Student event',
  organization: 'Test',
  description: 'test description '.repeat(12),
  url: 'https://example.org/',
}
const renderHome = () =>
  render(
    <MemoryRouter>
      <AuthProvider>
        <SavedProvider>
          <Routes>
            <Route path="/" element={<LandingPage />} />
            <Route path="/browse" element={<LandingPage browseOnly />} />
          </Routes>
        </SavedProvider>
      </AuthProvider>
    </MemoryRouter>,
  )
beforeEach(() => {
  vi.stubGlobal('scrollTo', vi.fn())
  api.mockReset()
  api.mockImplementation(async (path) =>
    path === '/bookmarks' ? [] : { content: [item], totalPages: 1, totalElements: 1 },
  )
})
afterEach(() => {
  vi.unstubAllGlobals()
  delete window.HTMLDialogElement.prototype.showModal
  delete window.HTMLDialogElement.prototype.close
})

describe('Discovery without a GPU', () => {
  it.each([
    ['Hackathons', 'HACKATHON'],
    ['Internships', 'INTERNSHIP'],
    ['Open Source', 'OPEN_SOURCE'],
    ['Competitions', 'COMPETITION'],
    ['Research', 'RESEARCH'],
    ['Scholarships', 'SCHOLARSHIP'],
    ['Fellowships', 'FELLOWSHIP'],
    ['Tech Events', 'EVENT'],
  ])('opens the browse page filtered by %s', async (title, type) => {
    renderHome()
    await screen.findByRole('button', { name: item.title })
    expect(document.querySelectorAll('.dh-satellite')).toHaveLength(8)
    await userEvent.click(screen.getByRole('button', { name: 'Browse ' + title }))
    expect(document.querySelector('.dh-orbit')).toBeNull()
    expect(screen.getByRole('button', { name: title, pressed: true })).toBeInTheDocument()
    expect(api).toHaveBeenCalledWith('/opportunities?page=0&size=9&type=' + type, { auth: false })
  })
  it('wraps arrow key navigation and activates the focused category', async () => {
    renderHome()
    screen.getByRole('button', { name: 'Browse Tech Events' }).focus()
    await userEvent.keyboard('{ArrowRight}')
    expect(screen.getByRole('button', { name: 'Browse Hackathons' })).toHaveFocus()
    await userEvent.keyboard('{Enter}')
    expect(api).toHaveBeenCalledWith('/opportunities?page=0&size=9&type=HACKATHON', { auth: false })
  })
  it('uses the public browse contract and omits empty or unsafe application links', async () => {
    renderHome()
    expect(await screen.findByRole('button', { name: item.title })).toBeInTheDocument()
    expect(api).toHaveBeenCalledWith('/opportunities?page=0&size=9', { auth: false })
    expect(document.querySelector('canvas')).toBeNull()
    expect(screen.getByRole('link', { name: 'Apply now' })).toHaveAttribute('href', item.url)
    expect(applyUrl({ ...item, url: 'javascript:alert(1)' })).toBeNull()
    expect(applyUrl({ ...item, url: '' })).toBeNull()
    expect(applyUrl({ ...item, daysUntilDeadline: -1 })).toBeNull()
    expect(deadline(item)).toBe('Rolling')
    expect(tileFor(item)).toBe(tileFor({ ...item }))
  })
  it('retries a failed query and displays empty results', async () => {
    api.mockImplementation(async (path) => {
      if (path === '/bookmarks') return []
      if (api.mock.calls.filter(([p]) => p.startsWith('/opportunities')).length === 1)
        throw Error('Offline')
      return { content: [], totalPages: 0, totalElements: 0 }
    })
    renderHome()
    await userEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    expect(await screen.findByText(/No opportunities found/)).toBeInTheDocument()
  })
  it('preserves the bookmark and returns focus when dismissing a preview', async () => {
    const user = userEvent.setup()
    const prototype = window.HTMLDialogElement.prototype
    // jsdom doesn't implement the native dialog lifecycle.
    prototype.showModal = function () {
      this.open = true
    }
    prototype.close = function () {
      this.open = false
    }
    renderHome()
    const open = await screen.findByRole('button', { name: item.title })
    await user.click(open)
    const preview = within(screen.getByRole('dialog'))
    await user.click(preview.getByText('View details'))
    expect(preview.getByText('Show less')).toBeInTheDocument()
    await user.click(preview.getByText('Save'))
    await preview.findByText('Saved')
    await user.click(preview.getByRole('button', { name: 'Close preview' }))
    expect(open).toHaveFocus()
    expect(screen.getByText('Saved')).toBeInTheDocument()
    expect(api).toHaveBeenCalledWith('/bookmarks/47', { method: 'POST' })
    expect(api).not.toHaveBeenCalledWith('/bookmarks/47', { method: 'DELETE' })
  })
  it('shares URL filtering and resets pagination', async () => {
    const user = userEvent.setup()
    renderHome()
    await user.click(screen.getByRole('button', { name: 'Hackathons' }))
    await user.type(screen.getByRole('searchbox'), 'open source{Enter}')
    expect(api).toHaveBeenCalledWith('/opportunities?page=0&size=9&keyword=open+source&type=HACKATHON', {
      auth: false,
    })
  })
})
