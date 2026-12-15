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
    <main className="mx-auto grid min-h-screen w-full max-w-6xl items-center gap-8 px-4 py-10 sm:px-6 lg:grid-cols-2 lg:gap-16 lg:px-8">
      <section className="max-w-xl">
        <p className="text-sm font-semibold uppercase tracking-[0.16em] text-sky-700">JobPulse</p>
        <p className="mt-4 text-4xl font-semibold leading-tight tracking-tight text-sky-950 sm:text-5xl">
          A calmer way to find your next role.
        </p>
        <p className="mt-5 max-w-lg text-lg leading-8 text-slate-600">
          A thoughtful job search starts with a clear profile and roles that fit your experience.
        </p>
      </section>

      <section className="glass-surface rounded-2xl p-5 sm:p-8">
        <h1 className="mb-2 text-2xl font-semibold">Sign in to JobPulse</h1>
        <p className="mb-6 text-slate-600">
          {devLogin ? (
            <>Local backend (dev profile): sign in with a dev account — no Google sign-in in dev mode.</>
          ) : (
            <>Upload a resume, check its details, and see fresh matching jobs. Sign-in uses your Google account; we never see your Google password.</>
          )}
        </p>

        {!devLogin && error && (
          <p role="alert" className="glass-danger-surface mb-4 rounded-xl p-3 text-sm text-red-800">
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
              onChange={(event) => setEmail(event.target.value)}
              className="w-full rounded border border-slate-300 px-3 py-2"
            />
            <button type="submit" className="glass-primary w-full text-center">
              Continue with dev account
            </button>
          </form>
        ) : (
          <a href={LOGIN_URL} className="glass-primary w-full text-center">
            Sign in with Google
          </a>
        )}

        <p className="mt-4 text-sm text-slate-600">
          Read our <Link to="/privacy" className="underline">privacy policy</Link> before you sign in.
        </p>
      </section>
    </main>
  )
}
