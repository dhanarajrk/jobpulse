# Dashboard Page Overrides

> **PROJECT:** JobPulse Analytics
> **Page Type:** SaaS Analytics Dashboard

> These page rules override the generated Master palette and components to match the requested light analytics dashboard.

---

## Layout

- Floating rounded-2xl navigation with brand, five links, pill search, notifications, and dark slate CTA.
- Asymmetric two-column bento layout: tall ARR Growth glass KPI at left; Revenue Distribution chart above a split Recent Transactions / Conversion Rate row at right.
- Stack the dashboard cards on narrow screens; keep chart labels readable and prevent page-level horizontal overflow.

## Palette and Surfaces

- Canvas mesh gradient: lavender `#E0D7FF`, sky `#D4EEFF`, peach `#FFE4D6`, with soft blurred ambient orbs.
- Frosted glass is strictly limited to the floating navigation and ARR Growth KPI card: `bg-white/45 backdrop-blur-xl border border-white/60 shadow-[0_8px_32px_rgba(31,38,135,0.07)] supports-[not(backdrop-filter)]:bg-white/95`.
- Revenue Distribution, Recent Transactions, and Conversion Rate remain crisp: `bg-white/90 border border-slate-200/80 rounded-2xl shadow-sm`.
- Use slate-900 metrics and slate text on white surfaces; preserve at least 4.5:1 body-text contrast. Green is reserved for positive growth and completed statuses; purple/indigo is chart emphasis.

## Components

- ARR Growth: `+24.8% vs last month`, `$1,482,900`, gradient-stroked spline area chart, and 12,480 active subscriptions with overlapping avatars.
- Revenue Distribution: January–December bar chart with a purple trend line.
- Recent Transactions: semantic table with Completed and Processing status pills.
- Conversion Rate: accessible 60% semi-circular gauge.
- Use inline SVG for charts and icons; no icon font, emoji, or added chart dependency.
- Keep visible keyboard focus and respect reduced motion.
