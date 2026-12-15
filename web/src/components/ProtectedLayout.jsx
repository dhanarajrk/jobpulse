import { useEffect, useState } from 'react'
import { Link, Navigate, Outlet, useNavigate } from 'react-router-dom'
import { getMe, logout } from '../api/client'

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
    return <main className="mx-auto max-w-xl p-8 text-slate-600">Checking your sign-in…</main>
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
        <div className="mx-auto flex min-h-16 max-w-6xl flex-wrap items-center justify-between gap-3 px-4 py-3 sm:px-6 lg:px-8">
          <Link to="/upload" className="flex min-h-11 items-center gap-2 rounded-md px-2 font-semibold tracking-tight text-sky-900 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-sky-700">
            <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" className="size-6 text-sky-700">
              <path d="M4 13.5h3l2-6 4 10 2-4h5" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
            </svg>
            JobPulse
          </Link>
          <div className="flex flex-wrap items-center justify-end gap-1 sm:gap-2">
            <span className="hidden px-2 text-sm text-slate-600 md:inline">{user.email}</span>
            <nav aria-label="Account navigation" className="flex items-center gap-1 sm:gap-2">
              <Link to="/saved-searches" className="flex min-h-11 items-center rounded-lg px-3 py-2 text-sm font-medium text-slate-700 transition-colors motion-reduce:transition-none hover:bg-sky-50 hover:text-sky-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-700">
                Saved searches
              </Link>
              <Link to="/account" className="flex min-h-11 items-center rounded-lg px-3 py-2 text-sm font-medium text-slate-700 transition-colors motion-reduce:transition-none hover:bg-sky-50 hover:text-sky-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-700">
                Account
              </Link>
              <button
                type="button"
                onClick={signOut}
                className="min-h-11 cursor-pointer rounded-lg border border-sky-200 px-3 py-2 text-sm font-medium text-sky-800 transition-colors motion-reduce:transition-none hover:bg-sky-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-700"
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
