import { useEffect, useState } from 'react'
import { deleteSavedSearch, getSavedSearches, updateSavedSearch } from '../api/client'
import Spinner from '../components/Spinner'

function formatDate(value) {
  return value ? new Date(value).toLocaleDateString() : 'Never'
}

export default function SavedSearchesPage() {
  const [items, setItems] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [busyId, setBusyId] = useState(null)

  useEffect(() => {
    getSavedSearches()
      .then((data) => setItems(Array.isArray(data) ? data : []))
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false))
  }, [])

  const act = async (id, action) => {
    setBusyId(id)
    setError('')
    try {
      await action()
    } catch (e) {
      setError(e.message)
    } finally {
      setBusyId(null)
    }
  }

  const toggle = (search) =>
    act(search.id, async () => {
      const updated = await updateSavedSearch(search.id, { digestEnabled: !search.digestEnabled })
      setItems((current) => current.map((s) => (s.id === search.id ? updated : s)))
    })

  const remove = (search) =>
    act(search.id, async () => {
      await deleteSavedSearch(search.id)
      setItems((current) => current.filter((s) => s.id !== search.id))
    })

  return (
    <main className="rise mx-auto max-w-3xl space-y-6 px-4 py-8 sm:px-6 sm:py-10">
      <h1 className="text-2xl font-semibold">Saved searches</h1>

      {error && (
        <p role="alert" className="glass-danger-surface rounded-xl p-3 text-red-800">
          {error}
        </p>
      )}

      {loading && (
        <p role="status" className="glass-surface flex items-center gap-2 rounded-2xl p-5 text-slate-700 sm:p-6">
          <Spinner className="size-5" /> Loading saved searches…
        </p>
      )}

      {!loading && items.length === 0 && !error && (
        <p className="glass-surface rounded-2xl p-5 text-slate-700 sm:p-6">
          No saved searches yet. Run a search and choose “Save this search” to get a daily digest of new jobs.
        </p>
      )}

      <ul className="space-y-3">
        {items.map((search, index) => (
          <li
            key={search.id}
            style={{ animationDelay: `${Math.min(index, 10) * 40}ms` }}
            className="rise glass-surface flex flex-wrap items-center justify-between gap-3 rounded-2xl p-4 transition-transform duration-300 hover:-translate-y-0.5"
          >
            <div>
              <p className="font-medium">{search.name}</p>
              <p className="text-sm text-slate-500">
                Daily digest: {search.digestEnabled ? 'on' : 'paused'} · Last digest:{' '}
                {formatDate(search.lastRunAt)}
              </p>
            </div>
            <span className="flex gap-2">
              <button
                type="button"
                onClick={() => toggle(search)}
                disabled={busyId === search.id}
                className="glass-surface-soft min-h-11 rounded-xl px-3 py-2 text-sm text-slate-700 disabled:opacity-50"
              >
                {busyId === search.id && <Spinner className="size-3.5" />}
                {search.digestEnabled ? 'Pause' : 'Resume'}
              </button>
              <button
                type="button"
                onClick={() => remove(search)}
                disabled={busyId === search.id}
                className="glass-danger-surface min-h-11 rounded-xl px-3 py-2 text-sm text-red-800 disabled:opacity-50"
              >
                Delete
              </button>
            </span>
          </li>
        ))}
      </ul>
    </main>
  )
}
