import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Routes, Route } from 'react-router-dom'
import { AuthProvider } from '../../auth/AuthContext.jsx'
import { SavedProvider } from '../../saved/SavedContext.jsx'
import { api } from '../../api/client.js'
import SavedPage from '../SavedPage.jsx'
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
const renderHome = (page = <LandingPage />) =>
  render(
    <MemoryRouter>
      <AuthProvider>
        <SavedProvider>
          <Routes>
            <Route path="/" element={page} />
            <Route path="/browse" element={<LandingPage browseOnly />} />
          </Routes>
        </SavedProvider>
      </AuthProvider>
    </MemoryRouter>,
  )
beforeEach(() => {
  // jsdom doesn't implement the native dialog lifecycle.
  const prototype = window.HTMLDialogElement.prototype
  prototype.showModal = function () {
    this.open = true
  }
  prototype.close = function () {
    this.open = false
  }
  vi.stubGlobal('scrollTo', vi.fn())
  api.mockReset()
  api.mockImplementation(async (path) =>
    path === '/bookmarks' ? [] : { content: [item], totalPages: 1, totalElements: 1 },
  )
})
afterEach(() => {
  cleanup()
  vi.useRealTimers()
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
  it('hides application links at the deadline even with zero calendar days left', async () => {
    const closing = {
      ...item,
      deadline: '2027-01-01T15:30:00',
      deadlineInstant: '2027-01-01T10:00:00Z',
      daysUntilDeadline: 0,
    }
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2027-01-01T09:59:59Z'))
    api.mockImplementation(async (path) => path === '/bookmarks' ? [] : { content: [closing] })
    await act(async () => { renderHome() })
    fireEvent.click(screen.getByRole('button', { name: item.title }))
    expect(screen.getAllByRole('link', { name: 'Apply now' })).toHaveLength(2)
    act(() => vi.advanceTimersByTime(1001))
    expect(screen.queryByRole('link', { name: 'Apply now' })).toBeNull()
    expect(within(screen.getByRole('dialog')).getByText(/^Closed/)).toBeInTheDocument()
    expect(screen.getByText('Closed', { selector: 'span' })).toBeInTheDocument()
  })

  it.each([true, false])('reconciles a delayed removal after dismissal (success %s)', async (ok) => {
    const user = userEvent.setup()
    let finish
    const pending = new Promise((resolve, reject) => {
      finish = () => ok ? resolve() : reject(new Error('Offline'))
    })
    api.mockImplementation(async (path, options) => {
      if (options?.method === 'DELETE') return pending
      if (path === '/bookmarks') return [{ ...item, opportunityId: item.id }]
      return item
    })
    renderHome(<SavedPage />)
    await user.click(await screen.findByRole('button', { name: item.title }))
    await user.click(await screen.findByRole('button', { name: 'Saved' }))
    await user.click(screen.getByRole('button', { name: 'Close preview' }))
    expect(screen.getByRole('article')).toBeInTheDocument()
    await act(async () => { finish() })
    if (ok) expect(screen.queryByRole('article')).toBeNull()
    else expect(screen.getByRole('article')).toBeInTheDocument()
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
