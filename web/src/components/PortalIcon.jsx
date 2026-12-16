const PORTALS = {
  linkedin: { label: 'in', bg: '#0a66c2' },
  indeed: { label: 'iD', bg: '#2164f3' },
  naukri: { label: 'N', bg: '#ed5a34' },
  foundit: { label: 'F', bg: '#d4145a' },
}

/** Portal monogram badge (no brand/logo assets fetched). Name text next to it carries the meaning. */
export function PortalIcon({ name }) {
  const key = String(name ?? '').toLowerCase()
  const portal = PORTALS[key] ?? { label: (key[0] ?? '?').toUpperCase(), bg: '#5b4fd6' }
  return (
    <span
      aria-hidden="true"
      className="inline-flex size-5 shrink-0 items-center justify-center rounded-md text-[10px] font-bold leading-none text-white"
      style={{ backgroundColor: portal.bg }}
    >
      {portal.label}
    </span>
  )
}

export function SearchIcon({ className = 'size-5 text-[#5b4fd6]' }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" className={`shrink-0 ${className}`}>
      <circle cx="11" cy="11" r="7" stroke="currentColor" strokeWidth="2" />
      <path d="m20 20-3.8-3.8" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
    </svg>
  )
}
