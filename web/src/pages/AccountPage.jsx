import { useState } from 'react'
import { Link, useNavigate, useOutletContext } from 'react-router-dom'
import { deleteMe, logout } from '../api/client'

export default function AccountPage() {
  const { user } = useOutletContext()
  const navigate = useNavigate()
  const [confirming, setConfirming] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  const signOut = async () => {
    try {
      await logout()
    } catch {
      // Go to the login page either way.
    }
    navigate('/login', { replace: true })
  }

  const removeAccount = async () => {
    setBusy(true)
    setError('')
    try {
      await deleteMe()
      navigate('/login', { replace: true })
    } catch (e) {
      setError(e.message)
      setBusy(false)
    }
  }

  return (
    <main className="mx-auto max-w-xl p-8">
      <h1 className="mb-4 text-2xl font-semibold">Account</h1>
      <p className="mb-6 text-slate-700">
        Signed in as <span className="font-medium">{user.email}</span>
        {user.name ? ` (${user.name})` : ''}
      </p>

      <div className="mb-8 flex gap-3">
        <button
          type="button"
          onClick={signOut}
          className="rounded border border-slate-300 px-4 py-2 hover:bg-slate-100"
        >
          Sign out
        </button>
        <Link to="/privacy" className="rounded border border-slate-300 px-4 py-2 hover:bg-slate-100">
          Privacy policy
        </Link>
      </div>

      <section className="rounded border border-red-200 bg-red-50 p-4">
        <h2 className="mb-1 font-semibold text-red-800">Delete account</h2>
        <p className="mb-3 text-sm text-red-700">
          This permanently deletes your account, sign-in tokens, saved resume profiles and saved
          searches. It cannot be undone.
        </p>
        {!confirming ? (
          <button
            type="button"
            onClick={() => setConfirming(true)}
            className="rounded border border-red-300 bg-white px-4 py-2 text-red-700 hover:bg-red-100"
          >
            Delete my account and all data
          </button>
        ) : (
          <span className="flex flex-wrap items-center gap-3">
            <button
              type="button"
              disabled={busy}
              onClick={removeAccount}
              className="rounded bg-red-600 px-4 py-2 font-medium text-white hover:bg-red-500 disabled:opacity-50"
            >
              Yes, delete everything
            </button>
            <button
              type="button"
              disabled={busy}
              onClick={() => setConfirming(false)}
              className="rounded border border-slate-300 bg-white px-4 py-2 hover:bg-slate-100"
            >
              Keep my account
            </button>
          </span>
        )}
        {error && (
          <p role="alert" className="mt-3 text-sm text-red-700">
            {error}
          </p>
        )}
      </section>
    </main>
  )
}
