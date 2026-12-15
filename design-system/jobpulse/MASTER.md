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
| Background | `#DFE7F5` | `--color-background` |
| Foreground | `#0C4A6E` | `--color-foreground` |
| Card | `rgba(255,255,255,0.28)` | `--color-card` |
| Card Foreground | `#0C4A6E` | `--color-card-foreground` |
| Muted | `#E7EFF5` | `--color-muted` |
| Muted Foreground | `#475569` | `--color-muted-foreground` |
| Border | `rgba(255,255,255,0.78)` | `--color-border` |
| Destructive | `#B91C1C` | `--color-destructive` |
| On Destructive | `#FFFFFF` | `--color-on-destructive` |
| Ring | `#0369A1` | `--color-ring` |

**Color Notes:** Light Liquid Glass theme: blue actions, a luminous lavender/sky/peach mesh, refractive translucent white surfaces, and dark readable text. Green is reserved for success.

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
| `--glass-blur` | `24px` | Main panels; navigation uses 28px |
| `--glass-fill` | `rgba(255,255,255,0.28)` | Main panels and cards |
| `--glass-border` | `rgba(255,255,255,0.78)` | Pearlescent glass edge |
| `--glass-shadow` | `0 28px 76px rgba(67,89,177,0.06), 0 10px 28px rgba(220,117,192,0.05), softer cyan/pink highlights` | Layering and refractive depth |

Use blur on glass surfaces and keep muted labels dark enough for contrast. The app intentionally retains its full glass treatment even when reduced transparency is requested; browsers without `backdrop-filter` use a semi-transparent tinted fill and refractive rim without blur.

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
  border: 1px solid transparent;
  border-radius: 28px 34px 30px 32px;
  background: radial-gradient(120% 140% at 4% 0%, rgba(255,255,255,0.46), transparent 50%) padding-box,
    linear-gradient(135deg, rgba(138,196,255,0.07), rgba(255,255,255,0.28), rgba(255,207,231,0.07)) padding-box,
    linear-gradient(135deg, #fff, rgba(123,206,255,0.46), rgba(183,160,255,0.32), rgba(255,167,220,0.52)) border-box;
  box-shadow: 0 28px 76px rgba(67,89,177,0.06), 0 10px 28px rgba(220,117,192,0.05),
    inset 0 1px 0 rgba(255,255,255,0.96), inset 1px 0 0 rgba(127,202,255,0.2),
    inset -1px -1px 0 rgba(242,154,218,0.18);
  backdrop-filter: blur(24px) saturate(135%);
}
```

Use `.glass-surface-soft` for nested content. Keep card geometry rounded and predictable for job details, but make the material itself liquid through a translucent tinted body, a prismatic blue-violet-pink rim, bright specular edges, and a soft colored glow. Keep body text dark with at least 4.5:1 contrast. The app intentionally keeps full blur even when `prefers-reduced-transparency` is set; darker muted labels and opaque form controls maintain readability.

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

**Style:** Liquid Glass (verified active style match: adaptive translucent material, lens-like highlights, and fluid-looking layers)

**Keywords:** Apple-inspired light UI, luminous lavender/sky/peach mesh, glass navigation and cards, optical highlights, readable content-first layout

**Best For:** Job search onboarding and data-entry flows where the glass is a surface treatment, not a substitute for hierarchy

**Key Effects:** 24px blur on content panels and 28px on navigation, a 28%-opacity white card base, softly tinted cyan-violet-pink edges, gentle inner highlights, and low-contrast colored shadows. Cards use 135% saturation to blend with the pastel mesh. Keep inputs mostly opaque and content separate from decorative highlights. The app retains full blur even when `prefers-reduced-transparency` is set; only browsers without `backdrop-filter` use the semi-transparent no-blur fallback.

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
