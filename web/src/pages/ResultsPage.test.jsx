import { act, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import ResultsPage from './ResultsPage'
import { createApplication, createSavedSearch, createSearch, deleteApplication, getApplications, tailorJob } from '../api/client'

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
  createApplication: vi.fn(async () => ({ id: 'app-1', status: 'WAITING_FOR_REPLY' })),
  deleteApplication: vi.fn(async () => {}),
  getApplications: vi.fn(async () => ({ items: [], page: 0, size: 50, totalElements: 0, totalPages: 1 })),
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
  getProfile: vi.fn(async () => ({
    id: 'profile-1',
    fullName: 'Test User',
    contact: { email: 'test@example.com', links: [] },
  })),
  updateProfile: vi.fn(async (id, profile) => profile),
  updateTailored: vi.fn(async (id, body) => body),
  tailoredDownloadUrl: (id, format) => `/api/tailored/${id}/resume.${format}`,
  tailorJob: vi.fn(async () => ({
    tailorId: 't-1',
    rating: 7.5,
    verdict: 'APPLY',
    strengths: ['Strong Java'],
    gaps: [],
    atsMatchPercent: 82,
    keywords: { covered: ['Java'], addable: [], notInProfile: [] },
    resume: {
      headline: 'Software Engineer 1 | Java',
      summary: 'Summary',
      skills: [{ group: 'Languages', items: ['Java'] }],
      experience: [{ title: 'Software Engineer', company: 'Acme', start: '2022-01', end: '2024-01', bullets: ['Built Java'] }],
      projects: [],
      education: [],
    },
    metricSuggestions: [],
    toolTrace: [{ tool: 'check_keyword_match', summary: '82% covered' }],
    mode: 'agent',
  })),
  getTailorStatus: vi.fn(async () => ({ currentModel: '' })),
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
    vi.mocked(createApplication).mockClear()
    vi.mocked(deleteApplication).mockClear()
    vi.mocked(getApplications).mockReset()
    vi.mocked(getApplications).mockResolvedValue({ items: [], page: 0, size: 50, totalElements: 0, totalPages: 1 })
    vi.mocked(tailorJob).mockClear()
    vi.mocked(createSearch).mockClear()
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
    expect(screen.getByRole('spinbutton', { name: /min score/i })).toHaveValue(0)
    const stream = instances[0]
    expect(stream).toBeInstanceOf(FakeEventSource)

    act(() => stream.emit('jobs', { source: 'good', jobs: [job('a', 'Older Lower', 50, 2)] }))
    expect(screen.getByText('Older Lower')).toBeInTheDocument()
    expect(screen.getByText((text, el) => el.classList.contains('skill-matched') && text.includes('Java'))).toBeInTheDocument()
    expect(screen.getByText((text, el) => el.classList.contains('skill-missing') && text.includes('Docker'))).toBeInTheDocument()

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
    const { container } = render(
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
    expect(screen.getByRole('heading', { name: /Search on portals/ })).toBeInTheDocument()
    expect(container.querySelector('span[style*="rgb(10, 102, 194)"]')).toHaveTextContent('in')
  })

  it('sends nothing to tailor before the click, and a second click shows the cached result', async () => {
    vi.stubEnv('VITE_FEATURE_TAILOR', 'true')
    try {
      render(
        <MemoryRouter initialEntries={['/results/search-1']}>
          <Routes>
            <Route path="/results/:searchId" element={<ResultsPage />} />
          </Routes>
        </MemoryRouter>,
      )
      await screen.findByRole('heading', { name: 'Fresh jobs for you' })
      act(() => instances[0].emit('jobs', { source: 'good', jobs: [job('a', 'Java Role', 90, 1)] }))
      expect(screen.getByText('Java Role')).toBeInTheDocument()
      expect(tailorJob).not.toHaveBeenCalled()

      fireEvent.click(screen.getByRole('button', { name: 'Tailor resume for this job' }))
      expect(await screen.findByText('7.5 / 10')).toBeInTheDocument()
      expect(tailorJob).toHaveBeenCalledTimes(1)

      fireEvent.click(screen.getByRole('button', { name: 'Close' }))
      expect(screen.queryByText('7.5 / 10')).not.toBeInTheDocument()

      fireEvent.click(screen.getByRole('button', { name: 'Tailor resume for this job' }))
      expect(await screen.findByText('7.5 / 10')).toBeInTheDocument()
      expect(tailorJob).toHaveBeenCalledTimes(1)
    } finally {
      vi.unstubAllEnvs()
    }
  })

  it('shows a Search button after freshness changes and reruns with the edited window', async () => {
    render(
      <MemoryRouter initialEntries={['/results/search-1']}>
        <Routes>
          <Route path="/results/:searchId" element={<ResultsPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await screen.findByRole('heading', { name: 'Fresh jobs for you' })
    expect(screen.queryByRole('button', { name: 'Search' })).not.toBeInTheDocument()

    fireEvent.change(screen.getByLabelText(/freshness/i), { target: { value: '14' } })
    fireEvent.click(await screen.findByRole('button', { name: 'Search' }))

    expect(createSearch).toHaveBeenCalledWith(expect.objectContaining({ maxAgeDays: 14, refresh: true }))
  })

  it('tags each job card with its source domain', async () => {
    render(
      <MemoryRouter initialEntries={['/results/search-1']}>
        <Routes>
          <Route path="/results/:searchId" element={<ResultsPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await screen.findByRole('heading', { name: 'Fresh jobs for you' })
    act(() =>
      instances[0].emit('jobs', {
        source: 'greenhouse',
        jobs: [{ ...job('a', 'Tagged Role', 90, 1), applyUrl: 'https://job-boards.greenhouse.io/acme/jobs/1' }],
      }),
    )

    expect(screen.getByText('Tagged Role')).toBeInTheDocument()
    expect(screen.getByText('Greenhouse')).toBeInTheDocument()
  })

  it('restores an already-marked job after the results page reloads', async () => {
    vi.mocked(getApplications).mockResolvedValue({
      items: [{ id: 'app-1', jobId: 'a', title: 'Java Role' }],
      page: 0,
      size: 50,
      totalElements: 1,
      totalPages: 1,
    })

    render(
      <MemoryRouter initialEntries={['/results/search-1']}>
        <Routes>
          <Route path="/results/:searchId" element={<ResultsPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await screen.findByRole('heading', { name: 'Fresh jobs for you' })
    act(() => instances[0].emit('jobs', { source: 'good', jobs: [job('a', 'Java Role', 90, 1)] }))

    expect(await screen.findByRole('button', { name: 'Applied' })).toHaveClass('marked')
  })

  it('marks a job as applied with the search profile snapshot', async () => {
    render(
      <MemoryRouter initialEntries={['/results/search-1']}>
        <Routes>
          <Route path="/results/:searchId" element={<ResultsPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await screen.findByRole('heading', { name: 'Fresh jobs for you' })
    act(() => instances[0].emit('jobs', { source: 'good', jobs: [job('a', 'Java Role', 90, 1)] }))
    expect(screen.getByText('Java Role')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Mark applied' }))

    expect(createApplication).toHaveBeenCalledWith(
      expect.objectContaining({
        jobId: 'a',
        title: 'Java Role',
        company: 'Acme',
        applyUrl: 'https://acme.example/a',
        profileId: 'profile-1',
      }),
    )
    const appliedButton = await screen.findByRole('button', { name: 'Applied' })
    expect(appliedButton).toHaveClass('marked')
    expect(appliedButton).not.toBeDisabled()

    fireEvent.click(appliedButton)

    expect(deleteApplication).toHaveBeenCalledWith('app-1')
    const unticked = await screen.findByRole('button', { name: 'Mark applied' })
    expect(unticked).not.toHaveClass('marked')
  })
})
