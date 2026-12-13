import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { LOGIN_URL } from '../api/client'

const ERRORS = {
  'unverified-email': 'Google did not confirm that this email belongs to you. Please sign in with a verified Google account.',
  oauth: 'Sign-in did not finish. Please try again.',
}

export default function LoginPage() {
  const [params] = useSearchParams()
  const error = ERRORS[params.get('error')]
  const [email, setEmail] = useState('dev@example.com')
  // Dev builds only (built with VITE_DEV_LOGIN=true): the backend runs the
  // dev profile, so /dev/login signs in without Google. Never set in prod builds.
  const devLogin = import.meta.env.VITE_DEV_LOGIN === 'true'

  return (
    <main className="mx-auto max-w-md p-8">
      <h1 className="mb-2 text-2xl font-semibold">Sign in to JobPulse</h1>
      <p className="mb-6 text-slate-600">
        {devLogin ? (
          <>Local backend (dev profile): sign in with a dev account — no Google sign-in in dev mode.</>
        ) : (
          <>Upload a resume, check its details, and see fresh matching jobs. Sign-in uses your Google
          account; we never see your Google password.</>
        )}
      </p>

      {!devLogin && error && (
        <p role="alert" className="mb-4 rounded border border-red-200 bg-red-50 p-3 text-sm text-red-700">
          {error}
        </p>
      )}

      {devLogin ? (
        <form method="get" action="/dev/login" className="space-y-3">
          <label className="block text-sm font-medium" htmlFor="dev-email">
            Dev account email
          </label>
          <input
            id="dev-email"
            name="email"
            type="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="w-full rounded border border-slate-300 px-3 py-2"
          />
          <button
            type="submit"
            className="block w-full rounded bg-slate-900 px-4 py-2 text-center font-medium text-white hover:bg-slate-700"
          >
            Continue with dev account
          </button>
        </form>
      ) : (
        <a
          href={LOGIN_URL}
          className="block rounded bg-slate-900 px-4 py-2 text-center font-medium text-white hover:bg-slate-700"
        >
          Sign in with Google
        </a>
      )}

      <p className="mt-4 text-sm text-slate-600">
        Read our <Link to="/privacy" className="underline">privacy policy</Link> before you sign in.
      </p>
    </main>
  )
}
