import { Link, useSearchParams } from 'react-router-dom'
import { LOGIN_URL } from '../api/client'

const ERRORS = {
  'unverified-email': 'Google did not confirm that this email belongs to you. Please sign in with a verified Google account.',
  oauth: 'Sign-in did not finish. Please try again.',
}

export default function LoginPage() {
  const [params] = useSearchParams()
  const error = ERRORS[params.get('error')]

  return (
    <main className="mx-auto max-w-md p-8">
      <h1 className="mb-2 text-2xl font-semibold">Sign in to JobPulse</h1>
      <p className="mb-6 text-slate-600">
        Upload a resume, check its details, and see fresh matching jobs. Sign-in uses your Google
        account; we never see your Google password.
      </p>

      {error && (
        <p role="alert" className="mb-4 rounded border border-red-200 bg-red-50 p-3 text-sm text-red-700">
          {error}
        </p>
      )}

      <a
        href={LOGIN_URL}
        className="block rounded bg-slate-900 px-4 py-2 text-center font-medium text-white hover:bg-slate-700"
      >
        Sign in with Google
      </a>

      <p className="mt-4 text-sm text-slate-600">
        Read our <Link to="/privacy" className="underline">privacy policy</Link> before you sign in.
      </p>

      {import.meta.env.DEV && (
        <p className="mt-6 text-sm">
          Local development only:{' '}
          <a href="/dev/login" className="underline">
            continue with a dev account
          </a>
        </p>
      )}
    </main>
  )
}
