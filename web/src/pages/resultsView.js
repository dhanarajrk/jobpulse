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

const SOURCE_LABELS = { greenhouse: 'Greenhouse', lever: 'Lever', ashby: 'Ashby', adzuna: 'Adzuna' }

const SOURCE_HOSTS = [
  ['greenhouse.io', 'Greenhouse'],
  ['lever.co', 'Lever'],
  ['ashbyhq.com', 'Ashby'],
  ['adzuna.', 'Adzuna'],
]

/** Small source-domain tag for a job card: Greenhouse / Lever / Adzuna, else the apply URL host. */
export function sourceTag(job) {
  if (job?.applyUrl) {
    try {
      const host = new URL(job.applyUrl).hostname.replace(/^www\./, '')
      const known = SOURCE_HOSTS.find(([part]) => host.includes(part))
      return known ? known[1] : host
    } catch {
      // fall through to the source id below
    }
  }
  return SOURCE_LABELS[job?.source] ?? job?.source ?? 'Unknown source'
}

function withinFreshness(job, freshnessDays, now) {
  if (!freshnessDays || freshnessDays === 'all' || freshnessDays === '0') return true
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

/**
 * Portal search links for one job card: opens Naukri/LinkedIn/Indeed/Foundit pre-filled
 * with the job title + city (+ freshness). Deep links only — we never fetch portal pages.
 */
export function portalLinks(job, freshnessDays) {
  if (!job?.title) return []
  const q = encodeURIComponent(job.title)
  const loc = encodeURIComponent(job.city || job.state || job.location || '')
  const days = Number(freshnessDays) || 0
  const slug = job.title.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '')
  return [
    { name: 'Naukri', url: `https://www.naukri.com/${slug}-jobs?k=${q}&l=${loc}${days ? `&jobAge=${days}` : ''}` },
    { name: 'LinkedIn', url: `https://www.linkedin.com/jobs/search/?keywords=${q}&location=${loc}${days ? `&f_TPR=r${days * 86400}` : ''}` },
    { name: 'Indeed', url: `https://www.indeed.co.in/jobs?q=${q}&l=${loc}${days ? `&fromage=${days}` : ''}` },
    { name: 'Foundit', url: `https://www.foundit.in/srp/results?query=${q}&locations=${loc}${days ? `&jobFreshness=${days}` : ''}` },
  ]
}

/** Merge a streamed batch into the list, replacing any job with the same id. */
export function mergeJobs(existing, batch) {
  const byId = new Map((existing ?? []).map((job) => [job.id, job]))
  for (const job of batch ?? []) byId.set(job.id, job)
  return [...byId.values()]
}
