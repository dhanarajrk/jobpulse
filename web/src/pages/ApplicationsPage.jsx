import { useEffect, useState } from 'react'
import { createPortal } from 'react-dom'
import { Link } from 'react-router-dom'
import { deleteApplication, getApplications, updateApplicationStatus } from '../api/client'
import Spinner from '../components/Spinner'
import { TrashIcon } from '../components/PortalIcon'

const PAGE_SIZE = 10

const STATUSES = [
  ['WAITING_FOR_REPLY', 'Waiting for reply'],
  ['INTERVIEWING', 'Interviewing'],
  ['SELECTED', 'Selected'],
  ['NOT_SELECTED', 'Not selected'],
]

const STATUS_CLASSES = {
  WAITING_FOR_REPLY: 'status-waiting',
  INTERVIEWING: 'status-interviewing',
  SELECTED: 'status-selected',
  NOT_SELECTED: 'status-not-selected',
}

function formatDate(value) {
  return value ? new Date(value).toLocaleDateString() : ''
}

/** The applied link shown as its own URL (protocol dropped), never a generic "Apply" button. */
function linkText(url) {
  return url.replace(/^https?:\/\//, '')
}

export default function ApplicationsPage() {
  const [items, setItems] = useState([])
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [totalElements, setTotalElements] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [busyId, setBusyId] = useState(null)
  const [pendingRemove, setPendingRemove] = useState(null)

  useEffect(() => {
    let active = true
    setLoading(true)
    getApplications(page, PAGE_SIZE)
      .then((data) => {
        if (!active) return
        setItems(Array.isArray(data) ? data : data.items ?? [])
        setTotalPages(data.totalPages ?? 0)
        setTotalElements(data.totalElements ?? (Array.isArray(data) ? data.length : 0))
      })
      .catch((e) => active && setError(e.message))
      .finally(() => active && setLoading(false))
    return () => {
      active = false
    }
  }, [page])

  const changeStatus = async (application, status) => {
    setBusyId(application.id)
    setError('')
    try {
      const updated = await updateApplicationStatus(application.id, status)
      setItems((current) => current.map((a) => (a.id === application.id ? updated : a)))
    } catch (e) {
      setError(e.message)
    } finally {
      setBusyId(null)
    }
  }

  useEffect(() => {
    if (!pendingRemove) return
    const onKey = (e) => {
      if (e.key === 'Escape' && busyId === null) setPendingRemove(null)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [pendingRemove, busyId])

  const confirmRemove = async () => {
    const application = pendingRemove
    if (!application) return
    setBusyId(application.id)
    setError('')
    try {
      await deleteApplication(application.id)
      setPendingRemove(null)
      const remaining = items.filter((a) => a.id !== application.id)
      if (remaining.length === 0 && page > 0) {
        setPage(page - 1)
        return
      }
      setItems(remaining)
      const total = totalElements - 1
      setTotalElements(total)
      setTotalPages(Math.ceil(total / PAGE_SIZE))
    } catch (e) {
      setPendingRemove(null)
      setError(e.message)
    } finally {
      setBusyId(null)
    }
  }

  return (
    <main className="rise mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6 sm:py-10">
      <h1 className="text-2xl font-semibold">Applications</h1>
      <p className="text-slate-600">Jobs you marked as applied, and where each one stands.</p>

      {error && (
        <p role="alert" className="glass-danger-surface rounded-xl p-3 text-red-800">
          {error}
        </p>
      )}

      {loading && (
        <p role="status" className="glass-surface flex items-center gap-2 rounded-2xl p-5 text-slate-700 sm:p-6">
          <Spinner className="size-5" /> Loading applications…
        </p>
      )}

      {!loading && totalElements === 0 && !error && (
        <p className="glass-surface rounded-2xl p-5 text-slate-700 sm:p-6">
          No applications yet. Mark a job as applied from the results page and it will show up here.{' '}
          <Link to="/upload" className="underline">
            Find jobs
          </Link>
        </p>
      )}

      <ul className="space-y-4">
        {items.map((application, index) => (
          <li
            key={application.id}
            style={{ animationDelay: `${Math.min(index, 10) * 40}ms` }}
            className="rise glass-surface flex flex-col gap-4 rounded-2xl p-5 transition-transform duration-300 hover:-translate-y-0.5 sm:flex-row sm:items-start sm:justify-between sm:p-6"
          >
            <div className="min-w-0 flex-1 space-y-1">
              <p className="text-lg leading-snug font-semibold">{application.title}</p>
              <p className="text-sm text-slate-600">
                {application.company}
                {application.location ? ` · ${application.location}` : ''}
              </p>
              <p className="text-sm text-slate-500">Applied {formatDate(application.createdAt)}</p>
              {application.applyUrl ? (
                <p className="pt-2 text-sm">
                  <span className="text-slate-500">Applied link: </span>
                  <a
                    href={application.applyUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    title={application.applyUrl}
                    className="font-medium break-all text-[#5b4fd6] underline underline-offset-2"
                  >
                    {linkText(application.applyUrl)}
                  </a>
                </p>
              ) : (
                <p className="pt-2 text-sm text-slate-400">No apply link</p>
              )}
            </div>
            <div className="w-full shrink-0 sm:w-56 sm:pt-1">
              <label className="block text-sm">
                <span className="mb-1.5 block font-medium text-slate-700">Status</span>
                <span className="flex items-center gap-2">
                  {busyId === application.id && <Spinner className="size-3.5 shrink-0" />}
                  <select
                    aria-label={`Status for ${application.title}`}
                    value={application.status}
                    disabled={busyId === application.id}
                    onChange={(e) => changeStatus(application, e.target.value)}
                    className={`status-select w-full min-w-0 rounded-xl border px-3 py-2.5 text-sm shadow-sm disabled:opacity-50 ${STATUS_CLASSES[application.status] ?? 'status-waiting'}`}
                  >
                    {STATUSES.map(([value, label]) => (
                      <option key={value} value={value}>
                        {label}
                      </option>
                    ))}
                  </select>
                  <button
                    type="button"
                    title="Remove application"
                    aria-label={`Remove ${application.title}`}
                    disabled={busyId === application.id}
                    onClick={() => setPendingRemove(application)}
                    className="inline-flex size-11 shrink-0 items-center justify-center rounded-full text-rose-700 transition hover:-translate-y-0.5 hover:bg-rose-600/10 disabled:opacity-50"
                  >
                    <TrashIcon />
                  </button>
                </span>
              </label>
            </div>
          </li>
        ))}
      </ul>

      {totalPages > 1 && (
        <nav aria-label="Applications pages" className="flex flex-wrap items-center justify-center gap-3">
          <button
            type="button"
            onClick={() => setPage((current) => Math.max(0, current - 1))}
            disabled={page <= 0 || loading}
            className="glass-surface-soft min-h-11 rounded-xl px-3 py-2 text-sm text-slate-700 disabled:opacity-50"
          >
            Previous
          </button>
          <span className="text-sm text-slate-600">
            Page {page + 1} of {totalPages} · {totalElements} applications
          </span>
          <button
            type="button"
            onClick={() => setPage((current) => Math.min(totalPages - 1, current + 1))}
            disabled={page + 1 >= totalPages || loading}
            className="glass-surface-soft min-h-11 rounded-xl px-3 py-2 text-sm text-slate-700 disabled:opacity-50"
          >
            Next
          </button>
        </nav>
      )}

      {/* Portal to body: inside <main class="rise"> the transform would trap `fixed` to the main box only. */}
      {pendingRemove &&
        createPortal(
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-[#5b4fd6]/15 p-4 backdrop-blur-md backdrop-saturate-150"
          onClick={() => busyId === null && setPendingRemove(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="remove-application-title"
            className="modal-card rise w-full max-w-sm p-6 text-slate-800"
            onClick={(e) => e.stopPropagation()}
          >
            <h2 id="remove-application-title" className="text-lg font-semibold text-[#2b2960]">
              Remove application?
            </h2>
            <p className="mt-2 text-sm text-slate-600">
              “{pendingRemove.title}” will be removed from your applications. This cannot be undone.
            </p>
            <div className="mt-5 flex justify-end gap-2">
              <button
                type="button"
                autoFocus
                disabled={busyId !== null}
                onClick={() => setPendingRemove(null)}
                className="glass-surface-soft min-h-11 rounded-xl px-4 text-sm text-slate-700 disabled:opacity-50"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={busyId === pendingRemove.id}
                onClick={confirmRemove}
                className="inline-flex min-h-11 items-center gap-2 rounded-xl bg-rose-600 px-4 text-sm font-medium text-white transition hover:bg-rose-700 disabled:opacity-60"
              >
                {busyId === pendingRemove.id && <Spinner className="size-3.5 text-white" />}
                {busyId === pendingRemove.id ? 'Removing…' : 'Delete'}
              </button>
            </div>
          </div>
        </div>,
        document.body,
      )}
    </main>
  )
}
