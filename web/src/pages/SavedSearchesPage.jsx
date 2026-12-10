import { useEffect, useState } from 'react'
import { deleteSavedSearch, getSavedSearches, updateSavedSearch } from '../api/client'

function formatDate(value) {
  return value ? new Date(value).toLocaleDateString() : 'Never'
}

export default function SavedSearchesPage() {
  const [items, setItems] = useState([])
  const [error, setError] = useState('')
  const [busyId, setBusyId] = useState(null)

  useEffect(() => {
    getSavedSearches()
      .then((data) => setItems(Array.isArray(data) ? data : []))
      .catch((e) => setError(e.message))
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
    <main className="mx-auto max-w-3xl space-y-6 p-8">
      <h1 className="text-2xl font-semibold">Saved searches</h1>

      {error && (
        <p role="alert" className="rounded border border-red-200 bg-red-50 p-3 text-red-700">
          {error}
        </p>
      )}

      {items.length === 0 && !error && (
        <p className="rounded border border-slate-200 bg-white p-6 text-slate-600">
          No saved searches yet. Run a search and choose “Save this search” to get a daily digest of new jobs.
        </p>
      )}

      <ul className="space-y-3">
        {items.map((search) => (
          <li
            key={search.id}
            className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm"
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
                className="rounded border border-slate-300 px-3 py-1.5 text-sm text-slate-700 hover:bg-slate-100 disabled:opacity-50"
              >
                {search.digestEnabled ? 'Pause' : 'Resume'}
              </button>
              <button
                type="button"
                onClick={() => remove(search)}
                disabled={busyId === search.id}
                className="rounded border border-red-200 px-3 py-1.5 text-sm text-red-700 hover:bg-red-50 disabled:opacity-50"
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
