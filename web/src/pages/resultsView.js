// Pure view logic for the results screen: client filters, sort and "posted X ago".

export function postedAgo(postedAt, now = Date.now()) {
  if (!postedAt) return 'date unknown'
  const minutes = Math.floor((now - new Date(postedAt).getTime()) / 60000)
  if (minutes < 1) return 'just now'
  if (minutes < 60) return `${minutes}m ago`
  const hours = Math.floor(minutes / 60)
  if (hours < 48) return `${hours}h ago`
  return `${Math.floor(hours / 24)}d ago`
}

function withinFreshness(job, freshnessDays, now) {
  if (!freshnessDays || freshnessDays === 'all') return true
  if (!job.postedAt) return true
  return new Date(job.postedAt).getTime() >= now - Number(freshnessDays) * 86400000
}

function withinScope(job, view) {
  if (view.scope === 'state') {
    return !view.state || (job.state && job.state.toLowerCase() === String(view.state).toLowerCase())
  }
  if (view.scope === 'city') {
    const cities = (view.locations ?? []).filter((v) => v && v.toLowerCase() !== 'remote')
    if (cities.length === 0) return true
    return job.city && cities.some((c) => String(c).toLowerCase() === job.city.toLowerCase())
  }
  return true
}

/** Apply the client-side filters and sort. Defaults: min score 40, sort by score. */
export function applyResultsView(jobs, view = {}, now = Date.now()) {
  const minScore = view.minScore === '' || view.minScore == null ? 40 : Number(view.minScore)
  const filtered = (jobs ?? []).filter(
    (job) =>
      job.score >= minScore &&
      (view.remoteOnly ? job.remote : true) &&
      (view.source && view.source !== 'all' ? job.source === view.source : true) &&
      withinFreshness(job, view.freshnessDays, now) &&
      withinScope(job, view),
  )
  const byDate = (a, b) => {
    if (!a.postedAt) return b.postedAt ? 1 : 0
    if (!b.postedAt) return -1
    return new Date(b.postedAt) - new Date(a.postedAt)
  }
  return view.sort === 'newest'
    ? [...filtered].sort(byDate)
    : [...filtered].sort((a, b) => b.score - a.score || byDate(a, b))
}

/** Merge a streamed batch into the list, replacing any job with the same id. */
export function mergeJobs(existing, batch) {
  const byId = new Map((existing ?? []).map((job) => [job.id, job]))
  for (const job of batch ?? []) byId.set(job.id, job)
  return [...byId.values()]
}
