import { Link } from 'react-router-dom'

const monthlyRevenue = [
  { month: 'Jan', value: 42, trend: 72 },
  { month: 'Feb', value: 54, trend: 77 },
  { month: 'Mar', value: 47, trend: 73 },
  { month: 'Apr', value: 68, trend: 82 },
  { month: 'May', value: 61, trend: 79 },
  { month: 'Jun', value: 74, trend: 87 },
  { month: 'Jul', value: 58, trend: 82 },
  { month: 'Aug', value: 82, trend: 94 },
  { month: 'Sep', value: 70, trend: 90 },
  { month: 'Oct', value: 90, trend: 101 },
  { month: 'Nov', value: 78, trend: 96 },
  { month: 'Dec', value: 100, trend: 110 },
]

const transactions = [
  { name: 'Acme Studio', date: 'Today, 10:42 AM', amount: '$2,400.00', status: 'Completed' },
  { name: 'Vertex Labs', date: 'Today, 9:18 AM', amount: '$1,850.00', status: 'Processing' },
  { name: 'Orbital Systems', date: 'Yesterday', amount: '$3,200.00', status: 'Completed' },
]

const navLinks = [
  { label: 'Dashboard', href: '#overview', active: true },
  { label: 'Analytics', href: '#revenue' },
  { label: 'Workflows', href: '#transactions' },
  { label: 'Team', href: '#team' },
  { label: 'Integrations', href: '#conversion' },
]

function BrandMark() {
  return (
    <svg aria-hidden="true" viewBox="0 0 36 36" fill="none" className="size-9 shrink-0">
      <rect width="36" height="36" rx="12" fill="#1E293B" />
      <path d="M8 21h5l3-9 5 14 3-8h4" stroke="white" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

function SearchIcon() {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" className="size-4 text-slate-500">
      <circle cx="10.8" cy="10.8" r="6.3" stroke="currentColor" strokeWidth="1.7" />
      <path d="m15.5 15.5 4 4" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" />
    </svg>
  )
}

function BellIcon() {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" className="size-5">
      <path d="M18 9a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9ZM10 21h4" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

function TrendChart() {
  return (
    <svg role="img" aria-label="ARR growth increased steadily from January to December" viewBox="0 0 420 190" className="mt-8 w-full overflow-visible">
      <defs>
        <linearGradient id="arr-line" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0%" stopColor="#6366F1" />
          <stop offset="100%" stopColor="#A855F7" />
        </linearGradient>
        <linearGradient id="arr-fill" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor="#8B5CF6" stopOpacity="0.24" />
          <stop offset="100%" stopColor="#8B5CF6" stopOpacity="0" />
        </linearGradient>
      </defs>
      {[24, 68, 112, 156].map((y) => <line key={y} x1="0" x2="420" y1={y} y2={y} stroke="#E2E8F0" strokeDasharray="4 6" />)}
      <path d="M0 143 C28 136 36 130 57 134 S91 122 111 126 S147 107 167 113 S201 95 222 100 S259 75 279 84 S315 63 334 70 S369 43 389 52 S410 38 420 31 V190 H0Z" fill="url(#arr-fill)" />
      <path d="M0 143 C28 136 36 130 57 134 S91 122 111 126 S147 107 167 113 S201 95 222 100 S259 75 279 84 S315 63 334 70 S369 43 389 52 S410 38 420 31" fill="none" stroke="url(#arr-line)" strokeWidth="3.5" strokeLinecap="round" />
      <circle cx="420" cy="31" r="5" fill="#A855F7" stroke="white" strokeWidth="3" />
      <text x="0" y="184" fill="#64748B" fontSize="11">JAN</text>
      <text x="126" y="184" fill="#64748B" fontSize="11">APR</text>
      <text x="270" y="184" fill="#64748B" fontSize="11">AUG</text>
      <text x="388" y="184" fill="#64748B" fontSize="11">DEC</text>
    </svg>
  )
}

function RevenueChart() {
  const barWidth = 28
  const gap = 25
  const chartTop = 18
  const chartBottom = 188
  const chartHeight = chartBottom - chartTop
  const points = monthlyRevenue.map((item, index) => {
    const x = 26 + index * (barWidth + gap) + barWidth / 2
    const y = chartBottom - (item.trend / 120) * chartHeight
    return `${x},${y}`
  }).join(' ')

  return (
    <svg role="img" aria-label="Monthly revenue bar chart from January to December with an upward trend line" viewBox="0 0 640 230" className="mt-5 h-auto w-full overflow-visible">
      <defs>
        <linearGradient id="revenue-bars" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor="#A78BFA" />
          <stop offset="100%" stopColor="#DDD6FE" />
        </linearGradient>
      </defs>
      {[0, 1, 2, 3].map((line) => {
        const y = chartTop + line * (chartHeight / 3)
        return <line key={line} x1="0" x2="640" y1={y} y2={y} stroke="#E2E8F0" strokeDasharray="4 6" />
      })}
      {monthlyRevenue.map((item, index) => {
        const height = (item.value / 120) * chartHeight
        const x = 26 + index * (barWidth + gap)
        return <rect key={item.month} x={x} y={chartBottom - height} width={barWidth} height={height} rx="8" fill="url(#revenue-bars)" />
      })}
      <polyline points={points} fill="none" stroke="#7C3AED" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round" />
      {monthlyRevenue.map((item, index) => {
        const x = 26 + index * (barWidth + gap) + barWidth / 2
        const y = chartBottom - (item.trend / 120) * chartHeight
        return <circle key={item.month} cx={x} cy={y} r="3.5" fill="white" stroke="#7C3AED" strokeWidth="2" />
      })}
      {monthlyRevenue.map((item, index) => (
        <text key={item.month} x={26 + index * (barWidth + gap) + barWidth / 2} y="218" fill="#64748B" fontSize="11" textAnchor="middle">{item.month}</text>
      ))}
    </svg>
  )
}

function ConversionGauge() {
  return (
    <svg role="img" aria-label="Conversion rate 60 percent" viewBox="0 0 220 140" className="mt-4 w-full max-w-[220px]">
      <path d="M20 112 A90 90 0 0 1 200 112" fill="none" stroke="#E2E8F0" strokeWidth="15" strokeLinecap="round" />
      <path d="M20 112 A90 90 0 0 1 200 112" fill="none" stroke="#7C3AED" strokeWidth="15" strokeLinecap="round" strokeDasharray="170 283" />
      <text x="110" y="91" fill="#0F172A" fontSize="32" fontWeight="700" textAnchor="middle">60%</text>
      <text x="110" y="112" fill="#64748B" fontSize="11" textAnchor="middle">conversion rate</text>
    </svg>
  )
}

function DashboardNav() {
  return (
    <header className="relative z-20 mx-auto flex max-w-[1440px] flex-wrap items-center justify-between gap-x-6 gap-y-3 rounded-2xl bg-white/45 px-4 py-3 backdrop-blur-xl border border-white/60 shadow-[0_8px_32px_rgba(31,38,135,0.07)] supports-[not(backdrop-filter)]:bg-white/95 sm:px-5 lg:flex-nowrap lg:px-6">
      <Link to="/dashboard" aria-label="JobPulse dashboard" className="flex min-h-11 shrink-0 items-center gap-2.5 rounded-xl text-slate-900 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-slate-700">
        <BrandMark />
        <span className="text-[17px] font-bold tracking-tight">JobPulse</span>
      </Link>
      <nav aria-label="Main navigation" className="order-3 flex w-full flex-wrap items-center justify-between gap-1 lg:order-none lg:w-auto lg:flex-1 lg:justify-center">
        {navLinks.map(({ label, href, active }) => (
          <a key={label} href={href} aria-current={active ? 'page' : undefined} className={`flex min-h-10 shrink-0 items-center rounded-xl px-3 text-[13px] font-medium transition-colors hover:bg-white/60 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-700 motion-reduce:transition-none ${active ? 'bg-white/65 text-slate-900' : 'text-slate-600 hover:text-slate-900'}`}>
            {label}
          </a>
        ))}
      </nav>
      <div className="flex min-w-0 flex-1 items-center justify-end gap-2 sm:gap-3 lg:flex-none">
        <label className="relative hidden min-w-0 sm:block sm:w-44 lg:w-52">
          <span className="sr-only">Search dashboard</span>
          <span className="pointer-events-none absolute inset-y-0 left-3 flex items-center"><SearchIcon /></span>
          <input type="search" placeholder="Search anything" className="!min-h-10 !w-full !rounded-full !border-white/70 !bg-white/55 !py-2 !pl-9 !pr-3 !text-sm !text-slate-800 !shadow-none placeholder:!text-slate-500" />
        </label>
        <button type="button" aria-label="Notifications, 3 unread" className="relative inline-flex size-11 shrink-0 cursor-pointer items-center justify-center rounded-full text-slate-600 transition-colors hover:bg-white/60 hover:text-slate-900 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-700 motion-reduce:transition-none">
          <BellIcon />
          <span aria-hidden="true" className="absolute right-[10px] top-[9px] size-2 rounded-full bg-violet-600 ring-2 ring-white" />
        </button>
        <Link to="/upload" className="inline-flex min-h-11 shrink-0 items-center justify-center rounded-xl bg-slate-900 px-4 text-sm font-semibold text-white shadow-sm transition-colors hover:bg-slate-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-900 motion-reduce:transition-none sm:px-5">
          Get Started
        </Link>
      </div>
    </header>
  )
}

export default function AnalyticsDashboard() {
  return (
    <main id="overview" className="analytics-canvas relative isolate min-h-screen overflow-hidden px-4 pb-10 pt-5 text-slate-900 sm:px-6 sm:pt-7 lg:px-8">
      <div aria-hidden="true" className="pointer-events-none absolute -left-20 top-28 z-0 size-72 rounded-full bg-violet-300/45 blur-[90px]" />
      <div aria-hidden="true" className="pointer-events-none absolute -right-20 top-[22rem] z-0 size-80 rounded-full bg-sky-300/45 blur-[100px]" />
      <div aria-hidden="true" className="pointer-events-none absolute bottom-[-8rem] left-[38%] z-0 size-96 rounded-full bg-orange-200/55 blur-[110px]" />
      <div className="relative z-10 mx-auto max-w-[1440px]">
        <DashboardNav />

        <section className="mb-6 mt-8 flex flex-wrap items-end justify-between gap-3 sm:mb-7 sm:mt-9">
          <div>
            <p className="mb-1 text-sm font-semibold uppercase tracking-[0.12em] text-slate-600">Analytics overview</p>
            <h1 className="text-2xl font-bold tracking-tight text-slate-900 sm:text-[30px]">Your business at a glance</h1>
            <p className="mt-1 text-sm text-slate-600">Here’s what’s happening across your business.</p>
          </div>
          <span className="mb-1 inline-flex min-h-10 items-center gap-2 rounded-xl border border-white/70 bg-white/55 px-3.5 text-sm font-medium text-slate-700 shadow-sm">
            <svg aria-hidden="true" viewBox="0 0 20 20" fill="none" className="size-4 text-slate-500"><path d="M5 2.5v3M15 2.5v3M3.5 7h13M4.5 4h11a1 1 0 0 1 1 1v10.5a1 1 0 0 1-1 1h-11a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1Z" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" /></svg>
            Last 12 months
          </span>
        </section>

        <div className="grid items-stretch gap-5 lg:grid-cols-[minmax(300px,0.82fr)_minmax(0,1.58fr)]">
          <section aria-labelledby="arr-title" className="flex min-h-[620px] flex-col rounded-2xl bg-white/45 p-5 backdrop-blur-xl border border-white/60 shadow-[0_8px_32px_rgba(31,38,135,0.07)] supports-[not(backdrop-filter)]:bg-white/95 sm:p-7 lg:min-h-[690px]">
            <div className="flex items-start justify-between gap-3">
              <div>
                <p className="text-xs font-bold tracking-[0.16em] text-slate-600">ARR GROWTH</p>
                <h2 id="arr-title" className="sr-only">Annual recurring revenue growth</h2>
              </div>
              <span className="inline-flex min-h-8 items-center gap-1 rounded-full bg-emerald-100 px-2.5 text-xs font-semibold text-emerald-800">
                <svg aria-hidden="true" viewBox="0 0 16 16" fill="none" className="size-3.5"><path d="m3 10 4-4 3 3 3-4M9.5 5H13v3.5" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" /></svg>
                +24.8% vs last month
              </span>
            </div>
            <p className="mt-5 text-[clamp(2.2rem,4vw,3rem)] font-bold leading-none tracking-[-0.055em] text-slate-900">$1,482,900</p>
            <p className="mt-2 text-sm text-slate-600">Annual recurring revenue</p>
            <TrendChart />
            <div className="mt-auto border-t border-slate-900/10 pt-5">
              <p className="mb-3 text-xs font-semibold uppercase tracking-[0.11em] text-slate-600">Active subscriptions</p>
              <div id="team" className="flex items-center justify-between gap-3">
                <p className="text-2xl font-bold tracking-tight text-slate-900">12,480</p>
                <div aria-label="Subscription team members" className="flex shrink-0 -space-x-2">
                  <span className="grid size-9 place-items-center rounded-full border-2 border-white bg-[#C4B5FD] text-[10px] font-bold text-violet-950">AL</span>
                  <span className="grid size-9 place-items-center rounded-full border-2 border-white bg-[#FBCFE8] text-[10px] font-bold text-pink-950">MK</span>
                  <span className="grid size-9 place-items-center rounded-full border-2 border-white bg-[#BAE6FD] text-[10px] font-bold text-sky-950">JD</span>
                  <span className="grid size-9 place-items-center rounded-full border-2 border-white bg-slate-900 text-[10px] font-bold text-white">+8</span>
                </div>
              </div>
              <p className="mt-1 text-xs text-slate-600">Across 38 plans</p>
            </div>
          </section>

          <div className="grid min-w-0 gap-5 lg:grid-rows-[minmax(365px,1.12fr)_minmax(280px,0.88fr)]">
            <section id="revenue" aria-labelledby="revenue-title" className="min-w-0 bg-white/90 border border-slate-200/80 rounded-2xl shadow-sm p-5 sm:p-6">
              <div className="flex flex-wrap items-start justify-between gap-3">
                <div>
                  <h2 id="revenue-title" className="text-base font-bold tracking-tight text-slate-900">Revenue Distribution</h2>
                  <p className="mt-1 text-sm text-slate-600">Monthly revenue performance</p>
                </div>
                <div className="flex items-center gap-2.5 text-xs font-medium text-slate-600">
                  <span className="flex items-center gap-1.5"><span className="size-2.5 rounded-sm bg-violet-300" /> Revenue</span>
                  <span className="flex items-center gap-1.5"><span className="h-0.5 w-3 rounded bg-violet-700" /> Trend</span>
                </div>
              </div>
              <RevenueChart />
            </section>

            <div className="grid min-w-0 gap-5 sm:grid-cols-[minmax(0,1.35fr)_minmax(240px,0.85fr)]">
              <section id="transactions" aria-labelledby="transactions-title" className="min-w-0 bg-white/90 border border-slate-200/80 rounded-2xl shadow-sm p-5 sm:p-6">
                <div className="mb-4 flex items-center justify-between gap-2">
                  <div>
                    <h2 id="transactions-title" className="text-base font-bold tracking-tight text-slate-900">Recent Transactions</h2>
                    <p className="mt-1 text-xs text-slate-600">Latest payments from customers</p>
                  </div>
                  <a href="#transactions" className="min-h-10 shrink-0 rounded-lg px-2.5 py-2 text-xs font-semibold text-violet-800 transition-colors hover:bg-violet-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-violet-700 motion-reduce:transition-none">View all</a>
                </div>
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead>
                      <tr className="border-b border-slate-200 text-[10px] font-semibold uppercase tracking-[0.09em] text-slate-600">
                        <th scope="col" className="pb-2.5 pr-2">Customer</th>
                        <th scope="col" className="pb-2.5 pr-2 text-right">Amount</th>
                        <th scope="col" className="pb-2.5 text-right">Status</th>
                      </tr>
                    </thead>
                    <tbody>
                      {transactions.map(({ name, date, amount, status }) => (
                        <tr key={name} className="border-b border-slate-100 last:border-0">
                          <th scope="row" className="max-w-[130px] py-3 pr-2 font-semibold text-slate-800">
                            <span className="block truncate">{name}</span>
                            <span className="mt-1 block truncate text-[10px] font-normal text-slate-600">{date}</span>
                          </th>
                          <td className="whitespace-nowrap py-3 pr-2 text-right font-semibold text-slate-800">{amount}</td>
                          <td className="py-3 text-right">
                            <span className={`inline-flex min-h-6 items-center whitespace-nowrap rounded-full px-2 text-[10px] font-semibold ${status === 'Completed' ? 'bg-emerald-100 text-emerald-800' : 'bg-amber-100 text-amber-900'}`}>{status}</span>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </section>

              <section id="conversion" aria-labelledby="conversion-title" className="flex min-w-0 flex-col items-center bg-white/90 border border-slate-200/80 rounded-2xl shadow-sm p-5 sm:p-6">
                <div className="w-full text-left">
                  <h2 id="conversion-title" className="text-base font-bold tracking-tight text-slate-900">Conversion Rate</h2>
                  <p className="mt-1 text-xs text-slate-600">Visitors to customers</p>
                </div>
                <ConversionGauge />
                <p className="-mt-1 text-xs font-medium text-emerald-800">+5.2% <span className="font-normal text-slate-600">vs last month</span></p>
              </section>
            </div>
          </div>
        </div>
      </div>
    </main>
  )
}
