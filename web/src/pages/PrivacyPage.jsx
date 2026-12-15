import { Link } from 'react-router-dom'

export default function PrivacyPage() {
  return (
    <main className="glass-surface mx-auto my-8 max-w-3xl rounded-2xl p-5 text-slate-800 sm:my-10 sm:p-8">
      <h1 className="mb-4 text-2xl font-semibold">Privacy policy</h1>
      <p className="mb-4 text-sm text-slate-500">Last updated: December 2026</p>

      <section className="mb-6">
        <h2 className="mb-1 font-semibold">What we store</h2>
        <ul className="list-disc space-y-1 pl-5">
          <li>Your Google account subject ID, email address and name (from sign-in with Google).</li>
          <li>Parsed resume profiles you save while using the service. Your uploaded resume file is deleted right after its text is extracted; we never keep the file.</li>
          <li>Saved job searches and the jobs matched to them.</li>
          <li>Sign-in tokens, kept only as a SHA-256 hash so an active session can be refreshed or revoked.</li>
        </ul>
      </section>

      <section className="mb-6">
        <h2 className="mb-1 font-semibold">How long we keep it</h2>
        <p>
          Resume profiles and saved searches stay until you delete them or delete your account.
          Refresh tokens expire after 14 days. When you delete your account, your user record,
          tokens, profiles and saved searches are deleted together.
        </p>
      </section>

      <section className="mb-6">
        <h2 className="mb-1 font-semibold">Your contact details and AI</h2>
        <p>
          Your name, email address, phone number, postal address and personal links are extracted
          locally and are never sent to any AI provider. Only the rest of the resume text (skills,
          experience, education) may be sent to an optional AI provider to improve parsing, and the
          app keeps working without AI.
        </p>
      </section>

      <section className="mb-6">
        <h2 className="mb-1 font-semibold">Third parties</h2>
        <ul className="list-disc space-y-1 pl-5">
          <li>Google, for sign-in (OAuth). We receive only your subject ID, email and name.</li>
          <li>Optional AI providers (Groq, Cloudflare Workers AI, OpenRouter, Google Gemini), which receive the PII-stripped resume text described above.</li>
          <li>Public job-board APIs (Greenhouse, Lever, Adzuna), which receive only search keywords and locations — never your resume or contact details.</li>
          <li>An email provider, only if email digests are enabled later; it receives your email address and search results.</li>
        </ul>
      </section>

      <section className="mb-6">
        <h2 className="mb-1 font-semibold">Your choices</h2>
        <p>
          Sign out at any time from the header. Delete your account and all associated data from the
          Account page; the deletion is permanent and immediate.
        </p>
      </section>

      <Link to="/login" className="underline">
        Back to sign-in
      </Link>
    </main>
  )
}
