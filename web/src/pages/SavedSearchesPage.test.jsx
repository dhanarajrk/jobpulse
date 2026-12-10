import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import SavedSearchesPage from './SavedSearchesPage'
import { deleteSavedSearch, getSavedSearches, updateSavedSearch } from '../api/client'

const enabled = {
  id: 's1',
  name: 'Java in Pune',
  digestEnabled: true,
  lastRunAt: '2026-01-01T07:30:00Z',
  createdAt: '2025-12-01T00:00:00Z',
}
const paused = { ...enabled, id: 's2', name: 'Old search', digestEnabled: false, lastRunAt: null }

vi.mock('../api/client', () => ({
  getSavedSearches: vi.fn(async () => [enabled, paused]),
  updateSavedSearch: vi.fn(async (id, patch) => ({ ...enabled, id, ...patch })),
  deleteSavedSearch: vi.fn(async () => null),
}))

function renderPage() {
  return render(
    <MemoryRouter>
      <SavedSearchesPage />
    </MemoryRouter>,
  )
}

describe('SavedSearchesPage', () => {
  beforeEach(() => {
    vi.mocked(getSavedSearches).mockClear()
    vi.mocked(updateSavedSearch).mockClear()
    vi.mocked(deleteSavedSearch).mockClear()
  })

  it('lists searches with pause state and last digest date', async () => {
    renderPage()
    expect(await screen.findByText('Java in Pune')).toBeInTheDocument()
    expect(screen.getByText('Old search')).toBeInTheDocument()
    expect(screen.getByText(/Daily digest: on/)).toBeInTheDocument()
    expect(screen.getByText(/Daily digest: paused/)).toBeInTheDocument()
    expect(screen.getByText(/Last digest: Never/)).toBeInTheDocument()
  })

  it('pauses an enabled search and deletes a search', async () => {
    renderPage()
    await screen.findByText('Java in Pune')

    fireEvent.click(screen.getAllByRole('button', { name: 'Pause' })[0])
    expect(await screen.findByText(/Daily digest: paused/)).toBeInTheDocument()
    expect(updateSavedSearch).toHaveBeenCalledWith('s1', { digestEnabled: false })

    fireEvent.click(screen.getAllByRole('button', { name: 'Delete' })[1])
    expect(deleteSavedSearch).toHaveBeenCalledWith('s2')
  })
})
