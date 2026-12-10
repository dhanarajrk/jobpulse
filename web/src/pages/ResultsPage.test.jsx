import { act, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import ResultsPage from './ResultsPage'
import { createSavedSearch } from '../api/client'

const instances = []

class FakeEventSource {
  constructor(url) {
    this.url = url
    this.listeners = {}
    instances.push(this)
  }

  addEventListener(name, fn) {
    this.listeners[name] = [...(this.listeners[name] ?? []), fn]
  }

  close() {}

  emit(name, data) {
    for (const fn of this.listeners[name] ?? []) fn({ data: JSON.stringify(data) })
  }
}

vi.mock('../api/client', () => ({
  createSearch: vi.fn(async () => ({ searchId: 'next' })),
  createSavedSearch: vi.fn(async () => ({ id: 'saved-1' })),
  getSearchResults: vi.fn(async () => ({
    searchId: 'search-1',
    profileId: 'profile-1',
    status: 'RUNNING',
    maxAgeDays: 7,
    scope: 'country',
    country: 'IN',
    locations: ['Pune'],
    jobs: [],
  })),
  getDeepLinks: vi.fn(async () => [{ portal: 'linkedin', url: 'https://www.linkedin.com/jobs/search/?keywords=Java' }]),
  searchStreamUrl: (id) => `/api/searches/${id}/stream`,
}))

function job(id, title, score, daysAgo) {
  return {
    id,
    source: 'good',
    title,
    company: 'Acme',
    location: 'Pune',
    city: 'Pune',
    state: 'Maharashtra',
    country: 'IN',
    remote: false,
    score,
    postedAt: new Date(Date.now() - daysAgo * 86400000).toISOString(),
    matchedSkills: ['Java'],
    missingSkills: ['Docker'],
    reasons: ['Matches 1 of 2 required skills'],
    applyUrl: `https://acme.example/${id}`,
  }
}

function titles() {
  return screen.getAllByRole('heading', { level: 3 }).map((el) => el.textContent)
}

describe('ResultsPage streaming', () => {
  beforeEach(() => {
    instances.length = 0
    global.EventSource = FakeEventSource
    vi.mocked(createSavedSearch).mockClear()
  })

  it('re-sorts when a new batch arrives and shows a failing source chip', async () => {
    render(
      <MemoryRouter initialEntries={['/results/search-1']}>
        <Routes>
          <Route path="/results/:searchId" element={<ResultsPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await screen.findByRole('heading', { name: 'Fresh jobs for you' })
    const stream = instances[0]
    expect(stream).toBeInstanceOf(FakeEventSource)

    act(() => stream.emit('jobs', { source: 'good', jobs: [job('a', 'Older Lower', 50, 2)] }))
    expect(screen.getByText('Older Lower')).toBeInTheDocument()

    act(() => stream.emit('source_error', { source: 'failing', message: 'boom' }))
    expect(screen.getByText(/failing: boom/)).toBeInTheDocument()

    act(() =>
      stream.emit('jobs', { source: 'good', jobs: [job('b', 'Newer Higher', 90, 1)] }),
    )
    expect(titles()).toEqual(['Newer Higher', 'Older Lower'])

    const apply = screen.getAllByRole('link', { name: 'Apply' })[0]
    expect(apply).toHaveAttribute('target', '_blank')
    expect(apply).toHaveAttribute('rel', 'noopener noreferrer')
  })

  it('saves this search with the current search values', async () => {
    render(
      <MemoryRouter initialEntries={['/results/search-1']}>
        <Routes>
          <Route path="/results/:searchId" element={<ResultsPage />} />
        </Routes>
      </MemoryRouter>,
    )

    const input = await screen.findByLabelText('Search name')
    fireEvent.change(input, { target: { value: 'Java jobs in Pune' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save this search' }))

    expect(await screen.findByText(/Saved\. Manage it/)).toBeInTheDocument()
    expect(createSavedSearch).toHaveBeenCalledWith(
      expect.objectContaining({
        name: 'Java jobs in Pune',
        profileId: 'profile-1',
        scope: 'country',
        digestEnabled: true,
      }),
    )
  })

  it('shows the portal links panel', async () => {
    render(
      <MemoryRouter initialEntries={['/results/search-1']}>
        <Routes>
          <Route path="/results/:searchId" element={<ResultsPage />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(await screen.findByRole('link', { name: 'linkedin' })).toHaveAttribute(
      'href',
      'https://www.linkedin.com/jobs/search/?keywords=Java',
    )
  })
})
