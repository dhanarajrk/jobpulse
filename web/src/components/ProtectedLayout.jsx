import { useEffect, useState } from 'react'
import { Link, Navigate, Outlet, useNavigate } from 'react-router-dom'
import { getMe, logout } from '../api/client'
import Spinner from './Spinner'

export default function ProtectedLayout() {
  const navigate = useNavigate()
  const [user, setUser] = useState(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let cancelled = false
    getMe()
      .then((me) => {
        if (!cancelled) setUser(me)
      })
      .catch(() => {
        if (!cancelled) setFailed(true)
      })
    return () => {
      cancelled = true
    }
  }, [])

  if (failed) {
    return <Navigate to="/login" replace />
  }
  if (!user) {
    return (
      <main className="mx-auto max-w-xl p-8 text-slate-600">
        <p role="status" className="flex items-center gap-2">
          <Spinner className="size-5" /> Checking your sign-in…
        </p>
      </main>
    )
  }

  const signOut = async () => {
    try {
      await logout()
    } catch {
      // The cookie is gone or already invalid; go to the login page either way.
    }
    navigate('/login', { replace: true })
  }

  return (
    <>
      <header className="glass-header">
        <div className="flex min-h-11 flex-wrap items-center justify-between gap-3">
          <Link to="/upload" className="flex min-h-11 items-center gap-2 rounded-md px-2 font-semibold tracking-tight text-[#1e1b4b] focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#5b4fd6]">
            <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" className="size-6 text-[#5b4fd6]">
              <path d="M4 13.5h3l2-6 4 10 2-4h5" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
            </svg>
            JobPulse
          </Link>
          <div className="flex flex-wrap items-center justify-end gap-1 sm:gap-2">
            <span className="hidden px-2 text-sm text-slate-600 md:inline">{user.email}</span>
            <nav aria-label="Account navigation" className="flex items-center gap-1 sm:gap-2">
              <Link to="/applications" className="glass-nav-link flex min-h-11 items-center rounded-xl px-3 py-2 text-sm font-medium focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#5b4fd6]">
                Applications
              </Link>
              <Link to="/saved-searches" className="glass-nav-link flex min-h-11 items-center rounded-xl px-3 py-2 text-sm font-medium focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#5b4fd6]">
                Saved searches
              </Link>
              <Link to="/account" className="glass-nav-link flex min-h-11 items-center rounded-xl px-3 py-2 text-sm font-medium focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#5b4fd6]">
                Account
              </Link>
              <button
                type="button"
                onClick={signOut}
                className="glass-secondary min-h-11 cursor-pointer rounded-xl px-3 py-2 text-sm font-medium focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#5b4fd6]"
              >
                Sign out
              </button>
            </nav>
          </div>
        </div>
      </header>
      <Outlet context={{ user }} />
    </>
  )
}
