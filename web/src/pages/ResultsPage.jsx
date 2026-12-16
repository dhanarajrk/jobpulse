import { useEffect, useMemo, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { createApplication, createSavedSearch, createSearch, deleteApplication, getApplications, getDeepLinks, getProfile, getSearchResults, searchStreamUrl } from '../api/client'
import { applyResultsView, mergeJobs, portalLinks, postedAgo, sourceTag } from './resultsView'
import TailorPanel from '../components/TailorPanel'
import Spinner from '../components/Spinner'
import { PortalIcon, SearchIcon } from '../components/PortalIcon'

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

function JobCard({ job, freshnessDays, tailorEnabled, tailorDisabled, onTailor, animationIndex = 0, marked = false, marking = false, onMarkApplied }) {
  return (
    <article
      style={{ animationDelay: `${Math.min(animationIndex, 10) * 40}ms` }}
      className="rise glass-surface flex flex-col gap-3 rounded-2xl p-4 transition-transform duration-300 hover:-translate-y-0.5 sm:flex-row sm:gap-4 sm:p-5"
    >
      <ScoreRing score={job.score} />
      <div className="min-w-0 flex-1 space-y-2">
        <div className="flex flex-wrap items-center gap-2">
          <h3 className="font-semibold">{job.title}</h3>
          <span className="glass-chip">{sourceTag(job)}</span>
          <span className="text-xs text-slate-500">{postedAgo(job.postedAt)}</span>
          {job.remote && <span className="glass-chip">Remote</span>}
          {!job.postedAt && (
            <span className="glass-chip">date unknown</span>
          )}
        </div>
        <p className="text-sm text-slate-600">
          {job.company} · {job.location || 'Location not stated'}
        </p>
        {(job.matchedSkills?.length > 0 || job.missingSkills?.length > 0) && (
          <p className="flex flex-wrap gap-1.5">
            {(job.matchedSkills ?? []).map((skill) => (
              <span key={`m-${skill}`} className="glass-chip skill-matched">
                <span aria-hidden="true">✓ </span>
                {skill}
              </span>
            ))}
            {(job.missingSkills ?? []).map((skill) => (
              <span key={`x-${skill}`} className="glass-chip skill-missing">
                <span aria-hidden="true">✕ </span>
                {skill}
              </span>
            ))}
          </p>
        )}
        {job.reasons?.length > 0 && <p className="text-xs text-slate-500">{job.reasons.join(' · ')}</p>}
        <p className="flex flex-wrap items-center gap-x-1.5 gap-y-1 text-xs text-slate-500">
          <SearchIcon className="size-3.5 text-[#5b4fd6]" />
          <span>Search this title on:</span>{' '}
          {portalLinks(job, freshnessDays).map((link, i) => (
            <span key={link.name} className="inline-flex items-center gap-1">
              {i > 0 && <span aria-hidden="true">·</span>}
              <PortalIcon name={link.name} />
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
              className="glass-primary text-sm"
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
              className="glass-surface-soft min-h-11 rounded-xl px-3 py-2 text-sm text-slate-700 disabled:opacity-50"
            >
              Tailor resume for this job
            </button>
          )}
          <button
            type="button"
            onClick={() => onMarkApplied(job)}
            disabled={marking}
            title={marked ? 'Click to remove the applied mark' : 'Mark this job as applied'}
            className={`tick-btn ml-auto inline-flex min-h-11 items-center gap-2 rounded-full px-4 py-2 text-sm font-medium transition-all duration-300 hover:-translate-y-0.5 disabled:opacity-60 ${
              marked
                ? 'marked border border-emerald-300 bg-emerald-500/15 text-emerald-800 shadow-sm'
                : 'glass-surface-soft text-slate-700'
            }`}
          >
            {marking ? (
              <Spinner className="size-4" />
            ) : (
              <svg viewBox="0 0 24 24" className="size-5 shrink-0" fill="none" aria-hidden="true">
                <circle cx="12" cy="12" r="9" stroke="currentColor" strokeWidth="1.8" opacity="0.45" />
                <path
                  className="tick-check"
                  d="M8 12.5 L10.8 15.2 L16.2 9"
                  stroke="currentColor"
                  strokeWidth="2.4"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
              </svg>
            )}
            {marked ? 'Applied' : 'Mark applied'}
          </button>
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
  const [refreshing, setRefreshing] = useState(false)
  const [saved, setSaved] = useState(false)
  const [titles, setTitles] = useState([])
  // Tailor results cached per job in this page; reopening a panel reuses them with no new run (spec 14.1).
  const [tailorCache, setTailorCache] = useState({})
  const [openTailorJobId, setOpenTailorJobId] = useState(null)
  const [tailorRunning, setTailorRunning] = useState(false)
  const [marked, setMarked] = useState({})
  const [markingId, setMarkingId] = useState(null)
  const eventSourceRef = useRef(null)
  const tailorEnabled = import.meta.env.VITE_FEATURE_TAILOR === 'true'

  useEffect(() => {
    let active = true

    // Restore already-marked jobs after navigation or a full page reload.
    const loadMarkedApplications = async (page = 0, collected = {}) => {
      const data = await getApplications(page, 50)
      for (const application of data.items ?? []) {
        if (application.jobId) collected[application.jobId] = application.id
      }
      if (page + 1 < (data.totalPages ?? 1)) {
        await loadMarkedApplications(page + 1, collected)
      } else if (active) {
        setMarked({ ...collected })
      }
    }
    loadMarkedApplications().catch((e) => active && setError(e.message))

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
    if (!search || refreshing) return
    setError('')
    setRefreshing(true)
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
    } finally {
      setRefreshing(false)
    }
  }

  // Toggle: untick deletes the application; tick creates it (id is kept per job for unticking).
  const markApplied = async (job) => {
    if (!search?.profileId || markingId) return
    const applicationId = marked[job.id]
    setMarkingId(job.id)
    setError('')
    try {
      if (applicationId) {
        await deleteApplication(applicationId)
        setMarked((current) => {
          const next = { ...current }
          delete next[job.id]
          return next
        })
      } else {
        const created = await createApplication({
          jobId: job.id,
          title: job.title,
          company: job.company,
          location: job.location,
          applyUrl: job.applyUrl,
          source: job.source,
          profileId: search.profileId,
        })
        setMarked((current) => ({ ...current, [job.id]: created?.id ?? true }))
      }
    } catch (e) {
      setError(e.message)
    } finally {
      setMarkingId(null)
    }
  }

  // Freshness/scope edits only change the view until a new search runs: offer Search when they differ.
  const paramsDirty =
    !!search &&
    (view.freshnessDays !== String(search.maxAgeDays ?? 7) || view.scope !== (search.scope ?? 'country'))

  return (
    <main className="rise mx-auto max-w-5xl space-y-6 px-4 py-8 sm:px-6 sm:py-10">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">Fresh jobs for you</h1>
        <button
          type="button"
          onClick={() => refresh()}
          disabled={!search || refreshing}
          className="glass-primary disabled:opacity-50"
        >
          {refreshing && <Spinner className="size-4 text-white" />}
          Refresh
        </button>
      </header>

      {error && (
        <p role="alert" className="glass-danger-surface rounded-xl p-3 text-red-800">
          {error}
        </p>
      )}

      <section className="glass-surface rounded-2xl p-4 sm:p-5">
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
              className="glass-primary disabled:opacity-50"
            >
              {saving && <Spinner className="size-4 text-white" />}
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
              <span key={name} className="glass-chip">
                {name}: {status.message || 'unavailable'}{count > 0 ? ` (${count})` : ''}
              </span>
            )
          }
          const loading = !finished && status?.state !== 'done'
          return (
            <span key={name} className="glass-chip inline-flex items-center gap-1.5">
              {loading && <Spinner className="size-3.5" />}
              {name}: {loading ? 'loading…' : 'done'} ({count})
            </span>
          )
        })}
      </div>

      <section className="glass-surface grid gap-3 rounded-2xl p-4 sm:grid-cols-6 sm:p-5">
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
              disabled={refreshing}
              className="glass-primary text-sm disabled:opacity-50"
            >
              {refreshing && <Spinner className="size-4 text-white" />}
              Search
            </button>
            <span className="pb-2 text-xs text-slate-500">
              Freshness or location changed — run a new search to apply it
            </span>
          </div>
        )}
      </section>

      {links.length > 0 && (
        <section className="glass-surface rounded-2xl p-4 sm:p-5">
          <h2 className="mb-2 flex items-center gap-2 font-semibold">
            <SearchIcon /> Search on portals
          </h2>
          <ul className="flex flex-wrap gap-2">
            {links.map((link) => (
              <li key={link.portal}>
                <a href={link.url} target="_blank" rel="noopener noreferrer" className="glass-chip inline-flex items-center gap-1.5">
                  <PortalIcon name={link.portal} />
                  {link.portal}
                </a>
              </li>
            ))}
          </ul>
        </section>
      )}

      <section className="space-y-4">
        {visible.map((job, index) => (
          <div key={job.id} className="space-y-4">
            <JobCard
              job={job}
              freshnessDays={view.freshnessDays}
              tailorEnabled={tailorEnabled}
              tailorDisabled={tailorRunning && openTailorJobId !== job.id}
              onTailor={(clicked) => setOpenTailorJobId(clicked.id)}
              animationIndex={index}
              marked={Boolean(marked[job.id])}
              marking={markingId === job.id}
              onMarkApplied={markApplied}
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
          <p className="glass-surface rounded-2xl p-6 text-center text-slate-700">
            No jobs match right now. Try a lower minimum score, a wider freshness window, or Refresh —
            new jobs appear here all the time.
          </p>
        )}
        {!finished && visible.length === 0 && (
          <p role="status" className="flex items-center justify-center gap-2 text-center text-slate-500">
            <Spinner className="size-5" /> Searching sources… results appear as each source finishes.
          </p>
        )}
      </section>
    </main>
  )
}
