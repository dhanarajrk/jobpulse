import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import ApplicationsPage from './ApplicationsPage'
import { deleteApplication, getApplications, updateApplicationStatus } from '../api/client'

function application(id, title, status) {
  return {
    id,
    jobId: `job-${id}`,
    title,
    company: 'Acme',
    location: 'Pune',
    applyUrl: `https://acme.example/${id}`,
    source: 'greenhouse',
    profileId: 'profile-1',
    profileLabel: 'Test User',
    status,
    createdAt: '2026-01-01T00:00:00Z',
    updatedAt: '2026-01-01T00:00:00Z',
  }
}

const page0 = {
  items: [application('a1', 'Java Developer', 'WAITING_FOR_REPLY'), application('a2', 'Backend Engineer', 'INTERVIEWING')],
  page: 0,
  size: 10,
  totalElements: 3,
  totalPages: 2,
}
const page1 = {
  items: [application('a3', 'React Developer', 'SELECTED')],
  page: 1,
  size: 10,
  totalElements: 3,
  totalPages: 2,
}

vi.mock('../api/client', () => ({
  getApplications: vi.fn(async (page = 0) => (page === 0 ? page0 : page1)),
  updateApplicationStatus: vi.fn(async (id, status) => {
    const found = [...page0.items, ...page1.items].find((a) => a.id === id)
    return { ...found, status }
  }),
  deleteApplication: vi.fn(async () => {}),
}))

function renderPage() {
  return render(
    <MemoryRouter>
      <ApplicationsPage />
    </MemoryRouter>,
  )
}

describe('ApplicationsPage', () => {
  beforeEach(() => {
    vi.mocked(getApplications).mockClear()
    vi.mocked(updateApplicationStatus).mockClear()
    vi.mocked(deleteApplication).mockClear()
  })

  it('lists applications with applied link as URL and coloured status', async () => {
    renderPage()
    expect(await screen.findByText('Java Developer')).toBeInTheDocument()
    expect(screen.queryByText(/Resume used/)).toBeNull()
    expect(screen.getAllByRole('link', { name: /acme\.example\/a1/ })[0]).toHaveAttribute(
      'href',
      'https://acme.example/a1',
    )
    expect(screen.queryByRole('link', { name: 'Apply' })).toBeNull()
    const select = screen.getByLabelText('Status for Java Developer')
    expect(select).toHaveValue('WAITING_FOR_REPLY')
    expect(select).toHaveClass('status-waiting')
    expect(screen.getByText(/Page 1 of 2/)).toBeInTheDocument()
  })

  it('updates the status from the dropdown and recolours it', async () => {
    renderPage()
    const select = await screen.findByLabelText('Status for Java Developer')

    fireEvent.change(select, { target: { value: 'INTERVIEWING' } })

    expect(updateApplicationStatus).toHaveBeenCalledWith('a1', 'INTERVIEWING')
    await vi.waitFor(() => expect(select).toHaveValue('INTERVIEWING'))
    expect(select).toHaveClass('status-interviewing')
  })

  it('removes an application after confirming in the popup', async () => {
    renderPage()
    await screen.findByText('Java Developer')

    fireEvent.click(screen.getByRole('button', { name: 'Remove Java Developer' }))

    expect(screen.getByRole('dialog')).toBeInTheDocument()
    expect(screen.getByText(/Java Developer.*will be removed/)).toBeInTheDocument()
    expect(deleteApplication).not.toHaveBeenCalled()

    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))

    expect(deleteApplication).toHaveBeenCalledWith('a1')
    await vi.waitFor(() => expect(screen.queryByText('Java Developer')).toBeNull())
    expect(screen.queryByText(/Page 1 of 2/)).toBeNull()
  })

  it('keeps the application when the popup is cancelled', async () => {
    renderPage()
    await screen.findByText('Java Developer')

    fireEvent.click(screen.getByRole('button', { name: 'Remove Java Developer' }))
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(screen.queryByRole('dialog')).toBeNull()
    expect(deleteApplication).not.toHaveBeenCalled()
    expect(screen.getByText('Java Developer')).toBeInTheDocument()
  })

  it('paginates to the next page', async () => {
    renderPage()
    await screen.findByText('Java Developer')

    fireEvent.click(screen.getByRole('button', { name: 'Next' }))

    expect(await screen.findByText('React Developer')).toBeInTheDocument()
    expect(getApplications).toHaveBeenCalledWith(1, 10)
    expect(screen.getByText(/Page 2 of 2/)).toBeInTheDocument()
  })
})
