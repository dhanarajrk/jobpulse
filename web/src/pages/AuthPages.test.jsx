import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Outlet, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import LoginPage from './LoginPage'
import PrivacyPage from './PrivacyPage'
import AccountPage from './AccountPage'
import ProtectedLayout from '../components/ProtectedLayout'
import { deleteMe, getMe } from '../api/client'

vi.mock('../api/client', () => ({
  LOGIN_URL: '/api/auth/login/google',
  getMe: vi.fn(),
  logout: vi.fn(async () => null),
  deleteMe: vi.fn(async () => null),
  refreshAccess: vi.fn(async () => false),
}))

beforeEach(() => {
  vi.clearAllMocks()
})

describe('LoginPage', () => {
  it('links to the server-side Google login', () => {
    render(
      <MemoryRouter initialEntries={['/login']}>
        <LoginPage />
      </MemoryRouter>,
    )
    expect(screen.getByRole('link', { name: 'Sign in with Google' }).getAttribute('href')).toBe(
      '/api/auth/login/google',
    )
    expect(screen.getByRole('link', { name: 'privacy policy' })).toBeInTheDocument()
  })

  it('dev mode shows no Google sign-in, only the dev account form', () => {
    vi.stubEnv('VITE_DEV_LOGIN', 'true')
    try {
      render(
        <MemoryRouter initialEntries={['/login']}>
          <LoginPage />
        </MemoryRouter>,
      )
      expect(screen.queryByRole('link', { name: 'Sign in with Google' })).toBeNull()
      const email = screen.getByLabelText('Dev account email')
      expect(email).toHaveValue('dev@example.com')
      expect(email.closest('form').getAttribute('action')).toBe('/dev/login')
      expect(screen.getByRole('button', { name: 'Continue with dev account' })).toBeInTheDocument()
    } finally {
      vi.unstubAllEnvs()
    }
  })

  it('shows an explanation for an unverified-email error', () => {
    render(
      <MemoryRouter initialEntries={['/login?error=unverified-email']}>
        <LoginPage />
      </MemoryRouter>,
    )
    expect(screen.getByRole('alert')).toHaveTextContent('did not confirm')
  })
})

describe('PrivacyPage', () => {
  it('explains storage, AI use and deletion', () => {
    render(
      <MemoryRouter>
        <PrivacyPage />
      </MemoryRouter>,
    )
    expect(screen.getByRole('heading', { name: 'Privacy policy' })).toBeInTheDocument()
    expect(screen.getByText(/never sent to any AI provider/)).toBeInTheDocument()
    expect(screen.getByText(/deleted right after its text is extracted/)).toBeInTheDocument()
  })
})

describe('ProtectedLayout', () => {
  function renderGuarded() {
    return render(
      <MemoryRouter initialEntries={['/upload']}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route element={<ProtectedLayout />}>
            <Route path="/upload" element={<p>secret page</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    )
  }

  it('redirects to /login when /me fails', async () => {
    getMe.mockRejectedValue(new Error('unauthorized'))
    renderGuarded()
    expect(await screen.findByRole('heading', { name: 'Sign in to JobPulse' })).toBeInTheDocument()
    expect(screen.queryByText('secret page')).not.toBeInTheDocument()
  })

  it('shows the signed-in email and the page when /me succeeds', async () => {
    getMe.mockResolvedValue({ id: 'u1', email: 'dev@example.com', name: 'Dev' })
    renderGuarded()
    expect(await screen.findByText('secret page')).toBeInTheDocument()
    expect(screen.getByText('dev@example.com')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Sign out' })).toBeInTheDocument()
  })
})

describe('AccountPage', () => {
  it('deletes the account after confirmation and returns to /login', async () => {
    function WithUser() {
      return <Outlet context={{ user: { email: 'dev@example.com' } }} />
    }
    render(
      <MemoryRouter initialEntries={['/account']}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route element={<WithUser />}>
            <Route path="/account" element={<AccountPage />} />
          </Route>
        </Routes>
      </MemoryRouter>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Delete my account and all data' }))
    fireEvent.click(screen.getByRole('button', { name: 'Yes, delete everything' }))

    expect(deleteMe).toHaveBeenCalledTimes(1)
    expect(await screen.findByRole('heading', { name: 'Sign in to JobPulse' })).toBeInTheDocument()
  })
})
