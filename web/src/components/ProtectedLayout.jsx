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
      <header className="flex items-center justify-between border-b border-slate-200 bg-white px-8 py-3">
        <span className="font-semibold">JobPulse</span>
        <span className="flex items-center gap-4 text-sm">
          <span className="text-slate-600">{user.email}</span>
          <Link to="/saved-searches" className="text-slate-700 underline">
            Saved searches
          </Link>
          <Link to="/account" className="text-slate-700 underline">
            Account
          </Link>
          <button
            type="button"
            onClick={signOut}
            className="rounded border border-slate-300 px-3 py-1 text-slate-700 hover:bg-slate-100"
          >
            Sign out
          </button>
        </span>
      </header>
      <Outlet context={{ user }} />
    </>
  )
}
