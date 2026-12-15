# Design System Master File

> **LOGIC:** When building a specific page, first check `design-system/pages/[page-name].md`.
> If that file exists, its rules **override** this Master file.
> If not, strictly follow the rules below.

---

**Project:** JobPulse
**Generated:** 2026-12-15 19:33:19
**Category:** Job Board/Recruitment

---

## Global Rules

### Color Palette

| Role | Value | CSS Variable |
|------|-------|--------------|
| Primary | `#0369A1` | `--color-primary` |
| On Primary | `#FFFFFF` | `--color-on-primary` |
| Secondary | `#0EA5E9` | `--color-secondary` |
| On Secondary | `#0F172A` | `--color-on-secondary` |
| Accent/CTA | `#0369A1` | `--color-accent` |
| On Accent/CTA | `#FFFFFF` | `--color-on-accent` |
| Background | `#E8E4F6` | `--color-background` |
| Foreground | `#0C4A6E` | `--color-foreground` |
| Card | `rgba(255,255,255,0.62)` | `--color-card` |
| Card Foreground | `#0C4A6E` | `--color-card-foreground` |
| Muted | `#E7EFF5` | `--color-muted` |
| Muted Foreground | `#475569` | `--color-muted-foreground` |
| Border | `rgba(255,255,255,0.84)` | `--color-border` |
| Destructive | `#B91C1C` | `--color-destructive` |
| On Destructive | `#FFFFFF` | `--color-on-destructive` |
| Ring | `#0369A1` | `--color-ring` |

**Color Notes:** Light glassmorphism theme: blue actions, a lavender/sky/peach ambient mesh, translucent white surfaces, and dark readable text. Green is reserved for success.

### Typography

- **Heading Font:** Platform system UI
- **Body Font:** Platform system UI
- **Stack:** `-apple-system, BlinkMacSystemFont, "Segoe UI", "Helvetica Neue", sans-serif`
- **Mood:** familiar, clean, modern, readable
- **Loading:** No remote font request; SF is used where available on Apple platforms, with Segoe UI on Windows.

### Spacing Variables

| Token | Value | Usage |
|-------|-------|-------|
| `--space-xs` | `4px` / `0.25rem` | Tight gaps |
| `--space-sm` | `8px` / `0.5rem` | Icon gaps, inline spacing |
| `--space-md` | `16px` / `1rem` | Standard padding |
| `--space-lg` | `24px` / `1.5rem` | Section padding |
| `--space-xl` | `32px` / `2rem` | Large gaps |
| `--space-2xl` | `48px` / `3rem` | Section margins |
| `--space-3xl` | `64px` / `4rem` | Hero padding |

### Glass and Depth Tokens

| Token | Value | Usage |
|-------|-------|-------|
| `--glass-blur` | `20px` | Main surfaces and navigation |
| `--glass-fill` | `rgba(255,255,255,0.62)` | Main panels and cards |
| `--glass-border` | `rgba(255,255,255,0.84)` | Soft glass edge |
| `--glass-shadow` | `0 16px 42px rgba(28,57,91,0.09), inset 0 1px 0 rgba(255,255,255,0.8)` | Layer separation |

Keep blur on key surfaces only. Use a high-opacity fallback when backdrop filters are unsupported or reduced transparency is requested.

---

## Component Specs

### Buttons

Use `.glass-primary` for the main action. Keep its blue background opaque enough for white text; provide a visible keyboard outline and do not move controls on hover. Buttons and form controls have a 44px minimum hit area. Secondary actions stay translucent with a clear border.

```css
.glass-primary {
  min-height: 44px;
  background: #0369A1;
  color: #FFFFFF;
  border-radius: 12px;
  padding: 10px 16px;
  font-weight: 600;
}

.glass-primary:focus-visible {
  outline: 2px solid #0369A1;
  outline-offset: 2px;
}
```

### Cards

```css
.glass-surface {
  border: 1px solid rgba(255,255,255,0.84);
  background: rgba(255,255,255,0.62);
  box-shadow: 0 16px 42px rgba(28,57,91,0.09), inset 0 1px 0 rgba(255,255,255,0.8);
  backdrop-filter: blur(20px) saturate(145%);
  -webkit-backdrop-filter: blur(20px) saturate(145%);
}
```

Use the softer `.glass-surface-soft` for nested content, not for long text over a busy background. Keep body text dark and verify at least 4.5:1 contrast on the composited surface. Respect reduced-transparency settings and include an opaque fallback.

### Inputs

```css
input, select, textarea {
  background: rgba(255,255,255,0.84);
  color: #0F172A;
  border: 1px solid rgba(71,85,105,0.32);
  border-radius: 12px;
  font-size: 16px;
}

input:focus-visible, select:focus-visible, textarea:focus-visible {
  outline: 2px solid #0369A1;
  outline-offset: 2px;
}
```

Keep form controls readable and nearly opaque even when surrounding panels are glass.

### Modals

```css
.modal-overlay {
  background: rgba(0, 0, 0, 0.5);
  backdrop-filter: blur(4px);
}

.modal {
  background: white;
  border-radius: 16px;
  padding: 32px;
  box-shadow: var(--shadow-xl);
  max-width: 500px;
  width: 90%;
}
```

---

## Style Guidelines

**Style:** Glassmorphism (verified active style match: translucent layered surfaces with 10–20px blur and subtle edges)

**Keywords:** light Apple-inspired UI, translucent frosted panels, lavender/sky/peach ambient background, restrained depth, readable content-first layout

**Best For:** Job search onboarding and data-entry flows where the glass is a surface treatment, not a substitute for hierarchy

**Key Effects:** 20px backdrop blur on key panels, 62%-opacity white card fill, delicate white edge and soft shadow. Keep inputs mostly opaque. Use high-opacity fallbacks for unsupported/reduced transparency and honor reduced-motion preferences. Do not put small text over busy, transparent backdrops.

**Font:** Platform system UI (`-apple-system`, SF where available, Segoe UI on Windows); no remote font download.

**Contrast:** Normal text must remain at least 4.5:1 on the composited surface; keyboard focus must stay visible.

### Page Pattern

**Pattern Name:** Funnel (3-Step Conversion)

- **Conversion Strategy:** Progressive disclosure. Show only essential info per step. Use progress indicators. Multiple CTAs.
- **CTA Placement:** Each step: mini-CTA. Final: main CTA
- **Section Order:** Hero > Step 1 (problem) > Step 2 (solution) > Step 3 (action) > CTA progression

---

## Anti-Patterns (Do NOT Use)

- ❌ Outdated forms
- ❌ Hidden filters

### Additional Forbidden Patterns

- ❌ **Emojis as icons** — Use SVG icons (Heroicons, Lucide, Simple Icons)
- ❌ **Missing cursor:pointer** — All clickable elements must have cursor:pointer
- ❌ **Layout-shifting hovers** — Avoid scale transforms that shift layout
- ❌ **Low contrast text** — Maintain 4.5:1 minimum contrast ratio
- ❌ **Instant state changes** — Always use transitions (150-300ms)
- ❌ **Invisible focus states** — Focus states must be visible for a11y

---

## Pre-Delivery Checklist

Before delivering any UI code, verify:

- [ ] No emojis used as icons (use SVG instead)
- [ ] All icons from consistent icon set (Heroicons/Lucide)
- [ ] `cursor-pointer` on all clickable elements
- [ ] Hover states with smooth transitions (150-300ms)
- [ ] Light mode: text contrast 4.5:1 minimum
- [ ] Focus states visible for keyboard navigation
- [ ] `prefers-reduced-motion` respected
- [ ] Responsive: 375px, 768px, 1024px, 1440px
- [ ] No content hidden behind fixed navbars
- [ ] No horizontal scroll on mobile
