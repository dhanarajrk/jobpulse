import { fireEvent, render, screen } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import TailorPanel from './TailorPanel'
import { getProfile, tailorJob, updateProfile, updateTailored } from '../api/client'

vi.mock('../api/client', () => ({
  getProfile: vi.fn(),
  updateProfile: vi.fn(async (id, profile) => profile),
  tailorJob: vi.fn(),
  getTailorStatus: vi.fn(async () => ({ currentModel: '' })),
  updateTailored: vi.fn(),
  tailoredDownloadUrl: (id, format) => `/api/tailored/${id}/resume.${format}`,
}))

const agentResult = {
  tailorId: 't-1',
  rating: 7.5,
  verdict: 'APPLY',
  strengths: ['Strong Java'],
  gaps: ['No Kubernetes'],
  atsMatchPercent: 82,
  beforeAtsMatchPercent: 41,
  keywords: { covered: ['Java'], addable: ['Spring Boot'], notInProfile: ['Kubernetes'] },
  resume: {
    headline: 'Software Engineer 1 | Java',
    summary: 'Java developer summary',
    skills: [{ group: 'Languages', items: ['Java'] }],
    experience: [
      { title: 'Software Engineer', company: 'Acme', start: '2022-01', end: '2024-01', bullets: ['Built Java service'] },
    ],
    projects: [{ name: 'Shop', techStack: ['Java'], bullets: ['Built shop'] }],
    education: [{ degree: 'B.Tech', institution: 'State University', startYear: 2018, endYear: 2022 }],
  },
  metricSuggestions: [
    { section: 'experience', entry: 'Acme', bullet: 'Built Java service', prompt: 'Add a number if true (users, team size).' },
  ],
  toolTrace: [{ tool: 'check_keyword_match', summary: '82% covered' }],
  mode: 'agent',
  model: 'openrouter (google/gemma-4-31b-it:free)',
}

const fallbackResult = {
  ...agentResult,
  rating: 6.0,
  verdict: 'APPLY_WITH_CHANGES',
  toolTrace: [],
  mode: 'deterministic_fallback',
  model: null,
}

const profileWithContact = {
  id: 'profile-1',
  fullName: 'Test User',
  contact: { email: 'test@example.com', phone: '', location: 'Pune', links: [] },
}

function panel(props = {}) {
  return render(
    <TailorPanel searchId="search-1" job={{ id: 'job-1', score: 60 }} profileId="profile-1" onClose={() => {}} {...props} />,
  )
}

describe('TailorPanel', () => {
  beforeEach(() => {
    vi.mocked(getProfile).mockReset().mockResolvedValue(profileWithContact)
    vi.mocked(tailorJob).mockReset()
    vi.mocked(updateProfile).mockClear()
    vi.mocked(updateTailored).mockReset()
  })

  it('renders an agent result with rating, verdict, ATS note, keyword groups, prompts and trace', () => {
    panel({ cachedResult: agentResult })

    expect(screen.getByText('7.5 / 10')).toBeInTheDocument()
    expect(screen.getByText('7.5 / 10')).toHaveClass('verdict-apply')
    expect(screen.getByText('Before — ATS key matches')).toBeInTheDocument()
    expect(screen.getByText('41%')).toBeInTheDocument()
    expect(screen.getByText('After — ATS key matches')).toBeInTheDocument()
    expect(screen.getByText('82%')).toBeInTheDocument()
    expect(screen.getByText('Tailored by openrouter (google/gemma-4-31b-it:free)')).toBeInTheDocument()
    expect(screen.getByText('Apply')).toBeInTheDocument()
    expect(screen.getByText('Strong Java')).toBeInTheDocument()
    expect(screen.getByText('No Kubernetes')).toBeInTheDocument()
    expect(screen.getByText(/ATS match 82%/)).toBeInTheDocument()
    expect(screen.getByText(/the app’s own estimate, not the score of other scanners/)).toBeInTheDocument()
    expect(screen.getByText('Covered')).toBeInTheDocument()
    expect(screen.getByText('You could add: you have evidence')).toBeInTheDocument()
    expect(screen.getByText('Not in your profile')).toBeInTheDocument()
    expect(screen.getByText('Spring Boot')).toBeInTheDocument()
    expect(screen.getByText('Spring Boot')).toHaveClass('skill-addable')
    expect(screen.getByText('Kubernetes')).toBeInTheDocument()
    expect(screen.getByText('Kubernetes')).toHaveClass('skill-missing')
    expect(screen.getByText('Add a number if true (users, team size).')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'How an ATS reads it' })).toBeInTheDocument()
    expect(screen.getByText((content, el) => el.tagName === 'PRE' && content.includes('SUMMARY'))).toBeInTheDocument()
    expect(screen.getByText(/check_keyword_match: 82% covered/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Download PDF' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Download .docx' })).toBeInTheDocument()
    expect(screen.queryByText('basic version (AI unavailable)')).not.toBeInTheDocument()
    // A cached result is shown as-is: opening the panel never starts a new run.
    expect(tailorJob).not.toHaveBeenCalled()
  })

  it('renders the deterministic fallback with the basic-version banner', () => {
    panel({ cachedResult: fallbackResult })

    expect(screen.getByText('basic version (AI unavailable)')).toBeInTheDocument()
    expect(screen.getByText('6.0 / 10')).toBeInTheDocument()
    expect(screen.getByText('6.0 / 10')).toHaveClass('verdict-changes')
    expect(screen.getByText('Apply with changes')).toBeInTheDocument()
    expect(screen.getByText('Apply with changes')).toHaveClass('verdict-changes')
    expect(tailorJob).not.toHaveBeenCalled()
  })

  it('runs once on open when contact details are present (the click already happened)', async () => {
    vi.mocked(tailorJob).mockResolvedValue(agentResult)
    panel()

    expect(await screen.findByText('7.5 / 10')).toBeInTheDocument()
    expect(getProfile).toHaveBeenCalledWith('profile-1')
    expect(tailorJob).toHaveBeenCalledTimes(1)
    expect(tailorJob).toHaveBeenCalledWith('search-1', 'job-1', expect.objectContaining({ regenerate: false }))
  })

  it('asks for contact details first and sends nothing to tailor until they are saved', async () => {
    vi.mocked(getProfile).mockResolvedValue({ id: 'profile-1', fullName: '', contact: { email: '', links: [] } })
    vi.mocked(tailorJob).mockResolvedValue(agentResult)
    panel()

    expect(await screen.findByText('Add your contact details first')).toBeInTheDocument()
    expect(tailorJob).not.toHaveBeenCalled()

    fireEvent.change(screen.getByLabelText('Full name'), { target: { value: 'Test User' } })
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'test@example.com' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save contact details and tailor' }))

    expect(await screen.findByText('7.5 / 10')).toBeInTheDocument()
    expect(updateProfile).toHaveBeenCalledWith(
      'profile-1',
      expect.objectContaining({ fullName: 'Test User', contact: expect.objectContaining({ email: 'test@example.com' }) }),
    )
    expect(tailorJob).toHaveBeenCalledTimes(1)
  })

  it('shows a clear timeout error when the run is aborted', async () => {
    vi.mocked(tailorJob).mockRejectedValue(Object.assign(new Error('aborted'), { name: 'AbortError' }))
    panel()

    expect(await screen.findByRole('alert')).toHaveTextContent(/timed out/)
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('saves edits with PUT and regenerates only on the Regenerate button', async () => {
    vi.mocked(updateTailored).mockImplementation(async (id, body) => body)
    vi.mocked(tailorJob).mockResolvedValue({ ...agentResult, rating: 8.0 })
    panel({ cachedResult: agentResult })

    fireEvent.change(screen.getByLabelText('Headline'), { target: { value: 'My headline' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save edits' }))

    expect(await screen.findByText('Saved')).toBeInTheDocument()
    expect(updateTailored).toHaveBeenCalledWith(
      't-1',
      expect.objectContaining({ resume: expect.objectContaining({ headline: 'My headline' }) }),
    )
    expect(tailorJob).not.toHaveBeenCalled()

    fireEvent.click(screen.getByRole('button', { name: 'Regenerate' }))
    expect(await screen.findByText('8.0 / 10')).toBeInTheDocument()
    expect(tailorJob).toHaveBeenCalledWith('search-1', 'job-1', expect.objectContaining({ regenerate: true }))
  })
})
