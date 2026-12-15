import { useEffect, useMemo, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { createSavedSearch, createSearch, getDeepLinks, getProfile, getSearchResults, searchStreamUrl } from '../api/client'
import { applyResultsView, mergeJobs, portalLinks, postedAgo, sourceTag } from './resultsView'
import TailorPanel from '../components/TailorPanel'

function ScoreRing({ score }) {
  const value = Math.max(0, Math.min(100, Math.round(score ?? 0)))
  const circumference = 2 * Math.PI * 16
  return (
    <span className="relative inline-flex h-11 w-11 shrink-0 items-center justify-center" title={`Score ${value}`}>
      <svg viewBox="0 0 40 40" className="h-11 w-11 -rotate-90">
        <circle cx="20" cy="20" r="16" fill="none" stroke="#e2e8f0" strokeWidth="4" />
        <circle
          cx="20" cy="20" r="16" fill="none" stroke={value >= 70 ? '#16a34a' : value >= 40 ? '#d97706' : '#dc2626'}
          strokeWidth="4" strokeLinecap="round" strokeDasharray={circumference}
          strokeDashoffset={circumference - (value / 100) * circumference}
        />
      </svg>
      <span className="absolute text-xs font-semibold">{value}</span>
    </span>
  )
}

function JobCard({ job, freshnessDays, tailorEnabled, tailorDisabled, onTailor }) {
  return (
    <article className="flex gap-4 rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
      <ScoreRing score={job.score} />
      <div className="min-w-0 flex-1 space-y-2">
        <div className="flex flex-wrap items-center gap-2">
          <h3 className="font-semibold">{job.title}</h3>
          <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">{sourceTag(job)}</span>
          <span className="text-xs text-slate-500">{postedAgo(job.postedAt)}</span>
          {job.remote && <span className="rounded bg-blue-50 px-2 py-0.5 text-xs text-blue-700">Remote</span>}
          {!job.postedAt && (
            <span className="rounded bg-amber-50 px-2 py-0.5 text-xs text-amber-700">date unknown</span>
          )}
        </div>
        <p className="text-sm text-slate-600">
          {job.company} · {job.location || 'Location not stated'}
        </p>
        {(job.matchedSkills?.length > 0 || job.missingSkills?.length > 0) && (
          <p className="flex flex-wrap gap-1.5">
            {(job.matchedSkills ?? []).map((skill) => (
              <span key={`m-${skill}`} className="rounded bg-green-50 px-2 py-0.5 text-xs text-green-700">
                {skill}
              </span>
            ))}
            {(job.missingSkills ?? []).map((skill) => (
              <span key={`x-${skill}`} className="rounded bg-amber-50 px-2 py-0.5 text-xs text-amber-700">
                {skill}
              </span>
            ))}
          </p>
        )}
        {job.reasons?.length > 0 && <p className="text-xs text-slate-500">{job.reasons.join(' · ')}</p>}
        <p className="text-xs text-slate-500">
          Search this title on:{' '}
          {portalLinks(job, freshnessDays).map((link, i) => (
            <span key={link.name}>
              {i > 0 && ' · '}
              <a href={link.url} target="_blank" rel="noopener noreferrer" className="underline">
                {link.name}
              </a>
            </span>
          ))}
        </p>
        <div className="flex flex-wrap items-center gap-3">
          {job.applyUrl ? (
            <a
              href={job.applyUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="rounded bg-slate-800 px-3 py-1.5 text-sm text-white"
            >
              Apply
            </a>
          ) : (
            <span className="text-sm text-slate-400">No apply link</span>
          )}
          {tailorEnabled && (
            <button
              type="button"
              onClick={() => onTailor(job)}
              disabled={tailorDisabled}
              className="rounded border border-slate-300 px-3 py-1.5 text-sm text-slate-700 disabled:opacity-50"
            >
              Tailor resume for this job
            </button>
          )}
        </div>
      </div>
    </article>
  )
}

export default function ResultsPage() {
  const { searchId } = useParams()
  const navigate = useNavigate()
  const [jobs, setJobs] = useState([])
  const [sources, setSources] = useState({})
  const [links, setLinks] = useState([])
  const [search, setSearch] = useState(null)
  const [finished, setFinished] = useState(false)
  const [error, setError] = useState('')
  const [view, setView] = useState({
    freshnessDays: '7',
    scope: 'country',
    remoteOnly: false,
    source: 'all',
    minScore: 0,
    sort: 'score',
  })
  const [saveName, setSaveName] = useState('')
  const [saveDigest, setSaveDigest] = useState(true)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)
  const [titles, setTitles] = useState([])
  // Tailor results cached per job in this page; reopening a panel reuses them with no new run (spec 14.1).
  const [tailorCache, setTailorCache] = useState({})
  const [openTailorJobId, setOpenTailorJobId] = useState(null)
  const [tailorRunning, setTailorRunning] = useState(false)
  const eventSourceRef = useRef(null)
  const tailorEnabled = import.meta.env.VITE_FEATURE_TAILOR === 'true'

  useEffect(() => {
    let active = true
    // New search (e.g. after a freshness rerun): drop the previous search's stream state.
    setSources({})
    setFinished(false)
    setError('')
    getSearchResults(searchId)
      .then((results) => {
        if (!active) return
        setSearch(results)
        setJobs(results.jobs ?? [])
        console.info('[JobPulse] loaded search', searchId, 'status:', results.status, 'jobs:', (results.jobs ?? []).length)
        setView((current) => ({
          ...current,
          freshnessDays: String(results.maxAgeDays ?? 7),
          scope: results.scope ?? 'country',
        }))
        if (results.status === 'DONE') setFinished(true)
      })
      .catch((e) => active && setError(e.message))
    getDeepLinks(searchId)
      .then((data) => active && setLinks(Array.isArray(data) ? data : data.links ?? []))
      .catch(() => active && setLinks([]))

    const source = new EventSource(searchStreamUrl(searchId))
    eventSourceRef.current = source
    source.addEventListener('source_started', (e) => {
      const { source: name } = JSON.parse(e.data)
      console.info('[JobPulse] source started:', name)
      setSources((current) => ({ ...current, [name]: { ...current[name], state: 'loading' } }))
    })
    source.addEventListener('jobs', (e) => {
      const data = JSON.parse(e.data)
      console.info('[JobPulse] jobs received from', data.source + ':', data.jobs?.length ?? 0)
      setJobs((current) => mergeJobs(current, data.jobs ?? []))
      setSources((current) => ({ ...current, [data.source]: { state: 'done', count: (current[data.source]?.count ?? 0) + (data.jobs?.length ?? 0) } }))
    })
    source.addEventListener('source_error', (e) => {
      const data = JSON.parse(e.data)
      console.warn('[JobPulse] source error:', data.source, data.message)
      setSources((current) => ({ ...current, [data.source]: { ...current[data.source], state: 'error', message: data.message } }))
    })
    source.addEventListener('done', () => {
      console.info('[JobPulse] search finished:', searchId)
      setFinished(true)
      source.close()
    })
    return () => {
      active = false
      source.close()
    }
  }, [searchId])

  // Show which titles this search is running for (the profile owns the title list).
  useEffect(() => {
    if (!search?.profileId) return
    let active = true
    getProfile(search.profileId)
      .then((profile) => active && setTitles(profile.targetTitles ?? []))
      .catch(() => {})
    return () => {
      active = false
    }
  }, [search?.profileId])

  const visible = useMemo(
    () =>
      applyResultsView(jobs, {
        ...view,
        state: search?.state,
        locations: search?.locations,
      }),
    [jobs, view, search],
  )
  const sourceNames = useMemo(
    () => [...new Set([...Object.keys(sources), ...jobs.map((job) => job.source)])],
    [sources, jobs],
  )
  const set = (patch) => setView((current) => ({ ...current, ...patch }))

  const saveSearch = async (e) => {
    e.preventDefault()
    if (!search || saving) return
    setSaving(true)
    setError('')
    try {
      await createSavedSearch({
        name: saveName.trim(),
        profileId: search.profileId,
        maxAgeDays: search.maxAgeDays,
        country: search.country,
        state: search.state || undefined,
        locations: search.locations,
        scope: search.scope,
        remoteOk: search.remoteOk,
        includeGlobalRemote: search.includeGlobalRemote,
        includeSeniorRoles: search.includeSeniorRoles,
        digestEnabled: saveDigest,
      })
      setSaved(true)
    } catch (err) {
      setError(err.message)
    } finally {
      setSaving(false)
    }
  }

  const refresh = async (useViewParams = false) => {
    if (!search) return
    setError('')
    try {
      const { searchId: nextId } = await createSearch({
        profileId: search.profileId,
        maxAgeDays: useViewParams ? Number(view.freshnessDays) : search.maxAgeDays,
        country: search.country,
        state: search.state || undefined,
        locations: search.locations,
        scope: useViewParams ? view.scope : search.scope,
        remoteOk: search.remoteOk,
        includeGlobalRemote: search.includeGlobalRemote,
        includeSeniorRoles: search.includeSeniorRoles,
        refresh: true,
        sources: search.sources?.length ? search.sources : undefined,
      })
      navigate(`/results/${nextId}`)
    } catch (e) {
      setError(e.message)
    }
  }

  // Freshness/scope edits only change the view until a new search runs: offer Search when they differ.
  const paramsDirty =
    !!search &&
    (view.freshnessDays !== String(search.maxAgeDays ?? 7) || view.scope !== (search.scope ?? 'country'))

  return (
    <main className="mx-auto max-w-4xl space-y-6 p-8">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">Fresh jobs for you</h1>
        <button
          type="button"
          onClick={() => refresh()}
          disabled={!search}
          className="rounded bg-slate-800 px-4 py-2 text-white disabled:opacity-50"
        >
          Refresh
        </button>
      </header>

      {error && (
        <p role="alert" className="rounded border border-red-200 bg-red-50 p-3 text-red-700">
          {error}
        </p>
      )}

      <section className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
        {saved ? (
          <p className="text-sm text-green-700">
            Saved. Manage it on the{' '}
            <Link to="/saved-searches" className="underline">
              Saved searches page
            </Link>
            .
          </p>
        ) : (
          <form onSubmit={saveSearch} className="flex flex-wrap items-end gap-3">
            <label className="text-sm">
              <span className="mb-1 block font-medium text-slate-700">Search name</span>
              <input
                value={saveName}
                onChange={(e) => setSaveName(e.target.value)}
                placeholder="e.g. Java jobs in Pune"
                className="rounded border border-slate-300 px-2 py-1.5"
              />
            </label>
            <label className="flex items-center gap-2 pb-1.5 text-sm">
              <input type="checkbox" checked={saveDigest} onChange={(e) => setSaveDigest(e.target.checked)} />
              Daily digest email
            </label>
            <button
              type="submit"
              disabled={!search || saving || !saveName.trim()}
              className="rounded bg-slate-800 px-4 py-2 text-white disabled:opacity-50"
            >
              Save this search
            </button>
          </form>
        )}
      </section>

      {titles.length > 0 && (
        <p className="text-sm text-slate-600">
          {finished ? 'Searched for' : 'Searching for'}: {titles.join(', ')}
        </p>
      )}

      <div className="flex flex-wrap gap-2" aria-label="Source status">
        {sourceNames.map((name) => {
          const status = sources[name]
                      const count = status?.count ?? jobs.filter((j) => j.source === name).length
          if (status?.state === 'error') {
            return (
              <span key={name} className="rounded bg-red-50 px-2 py-1 text-xs text-red-700">
                {name}: {status.message || 'unavailable'}{count > 0 ? ` (${count})` : ''}
              </span>
            )
          }
          return (
            <span key={name} className="rounded bg-slate-100 px-2 py-1 text-xs text-slate-700">
              {name}: {finished || status?.state === 'done' ? 'done' : 'loading…'} ({count})
            </span>
          )
        })}
      </div>

      <section className="grid gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm sm:grid-cols-6">
        <label className="text-sm">
          <span className="mb-1 block font-medium text-slate-700">Freshness</span>
          <select value={view.freshnessDays} onChange={(e) => set({ freshnessDays: e.target.value })} className="w-full rounded border border-slate-300 px-2 py-1.5">
            <option value="0">Any age</option>
            {[1, 3, 7, 14].map((days) => (
              <option key={days} value={days}>{days} days</option>
            ))}
          </select>
        </label>
        <label className="text-sm">
          <span className="mb-1 block font-medium text-slate-700">Location scope</span>
          <select value={view.scope} onChange={(e) => set({ scope: e.target.value })} className="w-full rounded border border-slate-300 px-2 py-1.5">
            <option value="city">My city</option>
            <option value="state">My state</option>
            <option value="country">Whole country</option>
          </select>
        </label>
        <label className="text-sm">
          <span className="mb-1 block font-medium text-slate-700">Source</span>
          <select value={view.source} onChange={(e) => set({ source: e.target.value })} className="w-full rounded border border-slate-300 px-2 py-1.5">
            <option value="all">All sources</option>
            {sourceNames.map((name) => (
              <option key={name} value={name}>{name}</option>
            ))}
          </select>
        </label>
        <label className="text-sm">
          <span className="mb-1 block font-medium text-slate-700">Min score</span>
          <input type="number" min="0" max="100" value={view.minScore} onChange={(e) => set({ minScore: e.target.value })} className="w-full rounded border border-slate-300 px-2 py-1.5" />
        </label>
        <label className="text-sm">
          <span className="mb-1 block font-medium text-slate-700">Sort by</span>
          <select value={view.sort} onChange={(e) => set({ sort: e.target.value })} className="w-full rounded border border-slate-300 px-2 py-1.5">
            <option value="score">Score</option>
            <option value="newest">Newest</option>
          </select>
        </label>
        <label className="flex items-end gap-2 pb-1.5 text-sm">
          <input type="checkbox" checked={view.remoteOnly} onChange={(e) => set({ remoteOnly: e.target.checked })} />
          Remote only
        </label>
        {paramsDirty && (
          <div className="flex items-end gap-2 pb-1 sm:col-span-6">
            <button
              type="button"
              onClick={() => refresh(true)}
              className="rounded bg-slate-800 px-4 py-2 text-sm text-white"
            >
              Search
            </button>
            <span className="pb-2 text-xs text-slate-500">
              Freshness or location changed — run a new search to apply it
            </span>
          </div>
        )}
      </section>

      {links.length > 0 && (
        <section className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <h2 className="mb-2 font-semibold">Search on portals</h2>
          <ul className="flex flex-wrap gap-2">
            {links.map((link) => (
              <li key={link.portal}>
                <a href={link.url} target="_blank" rel="noopener noreferrer" className="rounded bg-slate-100 px-3 py-1.5 text-sm text-slate-800">
                  {link.portal}
                </a>
              </li>
            ))}
          </ul>
        </section>
      )}

      <section className="space-y-4">
        {visible.map((job) => (
          <div key={job.id} className="space-y-4">
            <JobCard
              job={job}
              freshnessDays={view.freshnessDays}
              tailorEnabled={tailorEnabled}
              tailorDisabled={tailorRunning && openTailorJobId !== job.id}
              onTailor={(clicked) => setOpenTailorJobId(clicked.id)}
            />
            {tailorEnabled && openTailorJobId === job.id && (
              <TailorPanel
                searchId={searchId}
                job={job}
                profileId={search?.profileId}
                cachedResult={tailorCache[job.id] ?? null}
                onResult={(fresh) => setTailorCache((current) => ({ ...current, [job.id]: fresh }))}
                onClose={() => setOpenTailorJobId(null)}
                onRunningChange={setTailorRunning}
              />
            )}
          </div>
        ))}
        {finished && visible.length === 0 && (
          <p className="rounded border border-slate-200 bg-white p-6 text-center text-slate-600">
            No jobs match right now. Try a lower minimum score, a wider freshness window, or Refresh —
            new jobs appear here all the time.
          </p>
        )}
        {!finished && visible.length === 0 && (
          <p className="text-center text-slate-500">Searching sources… results appear as each source finishes.</p>
        )}
      </section>
    </main>
  )
}
