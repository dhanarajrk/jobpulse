import { useEffect, useRef, useState } from 'react'
import { getProfile, getTailorStatus, tailorJob, tailoredDownloadUrl, updateProfile, updateTailored } from '../api/client'
import { atsPreview, beforeAtsPercent, suggestionsForBullet, verdictClass, verdictLabel } from '../pages/tailorView'
import ContactFields from './ContactFields'
import Spinner from './Spinner'

const EMPTY_RESUME = { headline: '', summary: '', skills: [], experience: [], projects: [], education: [] }
const TIMEOUT_MS = 90000

function cloneResume(resume) {
  return resume ? JSON.parse(JSON.stringify(resume)) : { ...EMPTY_RESUME }
}

/** Drop blank bullets/items for saving; the user's non-blank edits are stored verbatim by the server. */
function cleanedResume(resume) {
  const clean = cloneResume(resume)
  clean.skills = (clean.skills ?? []).map((g) => ({ ...g, items: (g.items ?? []).filter((i) => String(i).trim()) }))
  clean.experience = (clean.experience ?? []).map((e) => ({ ...e, bullets: (e.bullets ?? []).filter((b) => String(b).trim()) }))
  clean.projects = (clean.projects ?? []).map((p) => ({ ...p, bullets: (p.bullets ?? []).filter((b) => String(b).trim()) }))
  return clean
}

function hasContact(profile) {
  return Boolean(profile?.fullName?.trim() && profile?.contact?.email?.trim())
}

function Field({ label, ariaLabel, value, onChange, type = 'text' }) {
  return (
    <label className="block text-sm">
      <span className="mb-1 block font-medium text-slate-700">{label}</span>
      <input
        type={type}
        aria-label={ariaLabel ?? label}
        value={value ?? ''}
        onChange={(e) => onChange(e.target.value)}
        className="w-full rounded border border-slate-300 px-3 py-2"
      />
    </label>
  )
}

export default function TailorPanel({ searchId, job, profileId, cachedResult = null, onResult = () => {}, onClose = () => {}, onRunningChange = () => {} }) {
  const [result, setResult] = useState(cachedResult)
  const [draft, setDraft] = useState(() => cloneResume(cachedResult?.resume))
  const [loading, setLoading] = useState(!cachedResult)
  const [currentModel, setCurrentModel] = useState('')
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)
  const [saving, setSaving] = useState(false)
  const [contactProfile, setContactProfile] = useState(null)
  const [contactName, setContactName] = useState('')
  const [contact, setContact] = useState({})
  const startedRef = useRef(false)

  useEffect(() => () => onRunningChange(false), [])

  useEffect(() => {
    if (!loading) return undefined
    const poll = () =>
      getTailorStatus()
        .then((s) => setCurrentModel(s?.currentModel || ''))
        .catch(() => {})
    poll()
    const timer = setInterval(poll, 2000)
    return () => clearInterval(timer)
  }, [loading])

  const setBusy = (value) => {
    setLoading(value)
    onRunningChange(value)
  }

  const applyResult = (fresh) => {
    setResult(fresh)
    setDraft(cloneResume(fresh?.resume))
    setSaved(false)
    onResult(fresh)
  }

  const runTailor = async (regenerate) => {
    setError('')
    setBusy(true)
    const controller = new AbortController()
    const timer = setTimeout(() => controller.abort(), TIMEOUT_MS)
    try {
      const fresh = await tailorJob(searchId, job.id, { regenerate, signal: controller.signal })
      applyResult(fresh)
    } catch (e) {
      setError(e?.name === 'AbortError'
        ? 'Tailoring timed out. Nothing was charged a second run — click Try again.'
        : e.message || 'Tailoring failed. Please try again.')
    } finally {
      clearTimeout(timer)
      setBusy(false)
    }
  }

  /** Runs once when the panel mounts from the click (or via Try again): contact check first, then one run. */
  const start = async () => {
    setError('')
    if (profileId) {
      setBusy(true)
      try {
        const profile = await getProfile(profileId)
        if (!hasContact(profile)) {
          setContactProfile(profile)
          setContactName(profile.fullName ?? '')
          setContact(profile.contact ?? {})
          setBusy(false)
          return
        }
      } catch (e) {
        setError(e.message)
        setBusy(false)
        return
      }
    }
    await runTailor(false)
  }

  useEffect(() => {
    if (cachedResult || startedRef.current) return
    startedRef.current = true
    start()
    // start() is recreated each render; startedRef guards the single click-triggered run.
  }, [])

  const saveContactAndTailor = async () => {
    setError('')
    setSaving(true)
    try {
      await updateProfile(profileId, { ...contactProfile, fullName: contactName, contact })
      setContactProfile(null)
      await runTailor(false)
    } catch (e) {
      setError(e.message)
    } finally {
      setSaving(false)
    }
  }

  const saveEdits = async () => {
    if (!result?.tailorId) return null
    setError('')
    setSaving(true)
    try {
      const updated = await updateTailored(result.tailorId, { ...result, resume: cleanedResume(draft) })
      applyResult(updated)
      setSaved(true)
      return updated
    } catch (e) {
      setError(e.message)
      return null
    } finally {
      setSaving(false)
    }
  }

  /** Downloads render the stored version, so save the current edits first. */
  const download = async (format) => {
    const stored = await saveEdits()
    const id = stored?.tailorId ?? result?.tailorId
    if (!stored || !id) return
    const anchor = document.createElement('a')
    anchor.href = tailoredDownloadUrl(id, format)
    anchor.download = ''
    document.body.appendChild(anchor)
    anchor.click()
    anchor.remove()
  }

  const updateEntry = (section, index, patch) =>
    setDraft((d) => ({ ...d, [section]: d[section].map((e, i) => (i === index ? { ...e, ...patch } : e)) }))

  const updateBullet = (section, entryIndex, bulletIndex, value) =>
    setDraft((d) => ({
      ...d,
      [section]: d[section].map((e, i) =>
        i === entryIndex ? { ...e, bullets: e.bullets.map((b, j) => (j === bulletIndex ? value : b)) } : e),
    }))

  const bulletsEditor = (section, entryIndex, entry, entryName) => (
    <div className="space-y-1.5">
      <span className="block text-sm font-medium text-slate-700">Bullets</span>
      {(entry.bullets ?? []).map((bullet, bulletIndex) => {
        const original = result?.resume?.[section]?.[entryIndex]?.bullets?.[bulletIndex] ?? bullet
        const prompts = suggestionsForBullet(result?.metricSuggestions, section, entryIndex, entryName, bulletIndex, original)
        return (
          <div key={bulletIndex}>
            <input
              aria-label={`${section} entry ${entryIndex + 1} bullet ${bulletIndex + 1}`}
              value={bullet}
              onChange={(e) => updateBullet(section, entryIndex, bulletIndex, e.target.value)}
              className="w-full rounded border border-slate-300 px-3 py-2 text-sm"
            />
            {prompts.map((s, i) => (
              <p key={i} className="mt-0.5 text-xs text-amber-700">{s.prompt}</p>
            ))}
          </div>
        )
      })}
      <button
        type="button"
        onClick={() => updateEntry(section, entryIndex, { bullets: [...(entry.bullets ?? []), ''] })}
        className="rounded border border-slate-300 px-3 py-1.5 text-sm"
      >
        Add bullet
      </button>
    </div>
  )

  if (contactProfile) {
    return (
      <section className="glass-warning-surface space-y-4 rounded-2xl p-5" aria-label="Contact details needed">
        <div className="flex items-start justify-between gap-3">
          <h3 className="font-semibold">Add your contact details first</h3>
          <button type="button" onClick={onClose} className="text-sm text-slate-600 hover:underline">Close</button>
        </div>
        <p className="text-sm text-slate-700">
          Your downloaded resume needs a name and email. They appear only in the file you download — never sent to AI.
        </p>
        <ContactFields fullName={contactName} contact={contact} onName={setContactName} onContact={setContact} />
        {error && <p role="alert" className="glass-danger-surface rounded-xl p-3 text-sm text-red-800">{error}</p>}
        <button
          type="button"
          onClick={saveContactAndTailor}
          disabled={saving || loading}
          className="glass-primary disabled:opacity-50"
        >
          {saving && <Spinner className="size-4 text-white" />}
          Save contact details and tailor
        </button>
      </section>
    )
  }

  if (!result) {
    return (
      <section className="glass-surface space-y-3 rounded-2xl p-5" aria-label="Tailor panel">
        <div className="flex items-start justify-between gap-3">
          <h3 className="font-semibold">Tailored resume</h3>
          <button type="button" onClick={onClose} className="text-sm text-slate-600 hover:underline">Close</button>
        </div>
        {error ? (
          <>
            <p role="alert" className="glass-danger-surface rounded-xl p-3 text-red-800">{error}</p>
            <button type="button" onClick={start} className="glass-primary">Try again</button>
          </>
        ) : (
          <div role="status" className="text-slate-600">
            <p className="flex items-center gap-2">
              <Spinner className="size-5" />
              Tailoring your resume for this job… this can take a minute or two on free models.
            </p>
            <ol className="mt-2 list-disc space-y-1 pl-5 text-sm">
              <li>Checking your contact details…</li>
              <li>Gathering evidence: job description, your profile, match score…</li>
              <li className="flex items-center gap-2">
                <Spinner className="size-3.5" /> Tailoring with {currentModel || 'AI'}…
              </li>
            </ol>
          </div>
        )}
      </section>
    )
  }

  const keywords = result.keywords ?? {}
  const tone = verdictClass(result.verdict, result.rating)
  const keywordGroup = (title, items, chipClass) => (
    <div>
      <h4 className="mb-1 text-sm font-medium text-slate-700">{title}</h4>
      {items?.length ? (
        <p className="flex flex-wrap gap-1.5">
          {items.map((item) => (
            <span key={item} className={`glass-chip ${chipClass}`}>{item}</span>
          ))}
        </p>
      ) : (
        <p className="text-sm text-slate-500">None</p>
      )}
    </div>
  )

  return (
    <section className="glass-surface space-y-5 rounded-2xl p-5" aria-label="Tailor panel">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h3 className="font-semibold">Tailored resume</h3>
        <button type="button" onClick={onClose} className="text-sm text-slate-600 hover:underline">Close</button>
      </div>

      {result.mode === 'deterministic_fallback' && (
        <p className="glass-chip inline-block">basic version (AI unavailable)</p>
      )}
      {result.model && <p className="text-sm text-slate-600">Tailored by {result.model}</p>}
      {error && <p role="alert" className="glass-danger-surface rounded-xl p-3 text-red-800">{error}</p>}
      {loading && (
        <p role="status" className="flex items-center gap-2 text-sm text-slate-600">
          <Spinner className="size-4" /> Regenerating…
        </p>
      )}

      <div className="glass-surface-soft rounded-xl p-3">
        <h4 className="mb-2 text-sm font-medium text-slate-700">Before and after tailoring</h4>
        <div className="grid gap-3 sm:grid-cols-2">
          <div>
            <p className="text-xs font-medium uppercase tracking-wide text-slate-500">Before — ATS key matches</p>
            <p className="text-lg font-semibold">{beforeAtsPercent(result, job)}%</p>
            <p className="text-xs text-slate-500">Job-description keywords already in your original profile</p>
          </div>
          <div>
            <p className="text-xs font-medium uppercase tracking-wide text-slate-500">After — ATS key matches</p>
            <p className="text-lg font-semibold">{Number(result.atsMatchPercent ?? 0).toFixed(0)}%</p>
            <p className="text-xs text-slate-500">Job-description keywords found in the tailored resume</p>
          </div>
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-3">
        <span className={`text-lg font-semibold ${tone}`}>{Number(result.rating ?? 0).toFixed(1)} / 10</span>
        <span className={`glass-chip ${tone}`}>{verdictLabel(result.verdict)}</span>
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <div>
          <h4 className="mb-1 text-sm font-medium text-slate-700">Strengths</h4>
          {result.strengths?.length ? (
            <ul className="list-disc space-y-1 pl-5 text-sm text-slate-700">{result.strengths.map((s, i) => <li key={i}>{s}</li>)}</ul>
          ) : <p className="text-sm text-slate-500">None listed</p>}
        </div>
        <div>
          <h4 className="mb-1 text-sm font-medium text-slate-700">Gaps</h4>
          {result.gaps?.length ? (
            <ul className="list-disc space-y-1 pl-5 text-sm text-slate-700">{result.gaps.map((g, i) => <li key={i}>{g}</li>)}</ul>
          ) : <p className="text-sm text-slate-500">None listed</p>}
        </div>
      </div>

      <div>
        <p className="font-semibold">ATS match {result.atsMatchPercent ?? 0}%</p>
        <p className="text-sm text-slate-500">the app&rsquo;s own estimate, not the score of other scanners</p>
      </div>

      <div className="space-y-3">
        {keywordGroup('Covered', keywords.covered, 'skill-matched')}
        {keywordGroup('You could add: you have evidence', keywords.addable, 'skill-addable')}
        {keywordGroup('Not in your profile', keywords.notInProfile, 'skill-missing')}
      </div>

      <div className="space-y-4 border-t border-slate-200 pt-4">
        <h4 className="font-semibold">Your tailored resume</h4>
        <Field label="Headline" value={draft.headline} onChange={(v) => setDraft((d) => ({ ...d, headline: v }))} />
        <label className="block text-sm">
          <span className="mb-1 block font-medium text-slate-700">Summary</span>
          <textarea rows={3} value={draft.summary ?? ''} onChange={(e) => setDraft((d) => ({ ...d, summary: e.target.value }))} className="w-full rounded border border-slate-300 px-3 py-2" />
        </label>

        <div className="space-y-3">
          <h5 className="text-sm font-medium text-slate-700">Skills</h5>
          {(draft.skills ?? []).map((group, i) => (
            <div key={i} className="grid gap-2 sm:grid-cols-[180px_1fr]">
              <Field label="Group" ariaLabel={`Skills group ${i + 1} name`} value={group.group}
                onChange={(v) => setDraft((d) => ({ ...d, skills: d.skills.map((g, j) => (j === i ? { ...g, group: v } : g)) }))} />
              <Field label="Items (comma separated)" ariaLabel={`Skills group ${i + 1} items`} value={(group.items ?? []).join(', ')}
                onChange={(v) => setDraft((d) => ({ ...d, skills: d.skills.map((g, j) => (j === i ? { ...g, items: v.split(',').map((s) => s.trim()).filter(Boolean) } : g)) }))} />
            </div>
          ))}
        </div>

        <div className="space-y-3">
          <h5 className="text-sm font-medium text-slate-700">Experience</h5>
          {(draft.experience ?? []).map((entry, i) => (
            <div key={i} className="glass-surface-soft space-y-2 rounded-xl p-3">
              <div className="grid gap-2 sm:grid-cols-2">
                <Field label="Title" ariaLabel={`Experience ${i + 1} title`} value={entry.title} onChange={(v) => updateEntry('experience', i, { title: v })} />
                <Field label="Company" ariaLabel={`Experience ${i + 1} company`} value={entry.company} onChange={(v) => updateEntry('experience', i, { company: v })} />
                <Field label="Start" ariaLabel={`Experience ${i + 1} start`} value={entry.start} onChange={(v) => updateEntry('experience', i, { start: v })} />
                <Field label="End" ariaLabel={`Experience ${i + 1} end`} value={entry.end} onChange={(v) => updateEntry('experience', i, { end: v })} />
              </div>
              {bulletsEditor('experience', i, entry, entry.company)}
            </div>
          ))}
        </div>

        <div className="space-y-3">
          <h5 className="text-sm font-medium text-slate-700">Projects</h5>
          {(draft.projects ?? []).map((entry, i) => (
            <div key={i} className="glass-surface-soft space-y-2 rounded-xl p-3">
              <div className="grid gap-2 sm:grid-cols-2">
                <Field label="Project name" ariaLabel={`Project ${i + 1} name`} value={entry.name} onChange={(v) => updateEntry('projects', i, { name: v })} />
                <Field label="Tech stack (comma separated)" ariaLabel={`Project ${i + 1} tech stack`} value={(entry.techStack ?? []).join(', ')}
                  onChange={(v) => updateEntry('projects', i, { techStack: v.split(',').map((s) => s.trim()).filter(Boolean) })} />
                <Field label="Dates" ariaLabel={`Project ${i + 1} dates`} value={entry.dates ?? ''} onChange={(v) => updateEntry('projects', i, { dates: v })} />
                <Field label="Links (comma separated)" ariaLabel={`Project ${i + 1} links`} value={(entry.links ?? []).join(', ')}
                  onChange={(v) => updateEntry('projects', i, { links: v.split(',').map((s) => s.trim()).filter(Boolean) })} />
              </div>
              {bulletsEditor('projects', i, entry, entry.name)}
            </div>
          ))}
        </div>

        <div className="space-y-3">
          <h5 className="text-sm font-medium text-slate-700">Education</h5>
          {(draft.education ?? []).map((entry, i) => (
            <div key={i} className="glass-surface-soft grid gap-2 rounded-xl p-3 sm:grid-cols-4">
              <Field label="Degree" ariaLabel={`Education ${i + 1} degree`} value={entry.degree} onChange={(v) => updateEntry('education', i, { degree: v })} />
              <Field label="Institution" ariaLabel={`Education ${i + 1} institution`} value={entry.institution} onChange={(v) => updateEntry('education', i, { institution: v })} />
              <Field label="Start year" ariaLabel={`Education ${i + 1} start year`} type="number" value={entry.startYear}
                onChange={(v) => updateEntry('education', i, { startYear: v === '' ? null : Number(v) })} />
              <Field label="End year" ariaLabel={`Education ${i + 1} end year`} type="number" value={entry.endYear}
                onChange={(v) => updateEntry('education', i, { endYear: v === '' ? null : Number(v) })} />
            </div>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button type="button" onClick={saveEdits} disabled={saving || loading} className="glass-primary disabled:opacity-50">
            {saving && <Spinner className="size-4 text-white" />}
            {saving ? 'Saving…' : 'Save edits'}
          </button>
          {saved && <span className="text-sm text-green-700">Saved</span>}
          <button type="button" onClick={() => download('pdf')} disabled={saving || loading} className="glass-primary disabled:opacity-50">
            Download PDF
          </button>
          <button type="button" onClick={() => download('docx')} disabled={saving || loading} className="glass-surface-soft min-h-11 rounded-xl px-4 py-2 disabled:opacity-50">
            Download .docx
          </button>
          <button type="button" onClick={() => runTailor(true)} disabled={loading} className="glass-surface-soft min-h-11 rounded-xl px-4 py-2 disabled:opacity-50">
            Regenerate
          </button>
        </div>
      </div>

      <div>
        <h4 className="mb-1 text-sm font-medium text-slate-700">How an ATS reads it</h4>
        <pre className="glass-surface-soft whitespace-pre-wrap rounded-xl p-3 text-sm">{atsPreview(draft)}</pre>
      </div>

      <div>
        <h4 className="mb-1 text-sm font-medium text-slate-700">How I decided</h4>
        {result.toolTrace?.length ? (
          <ul className="list-disc space-y-1 pl-5 text-sm text-slate-600">
            {result.toolTrace.map((step, i) => (
              <li key={i}>{step.summary ? `${step.tool}: ${step.summary}` : step.tool}</li>
            ))}
          </ul>
        ) : (
          <p className="text-sm text-slate-500">No tool calls were made for this version.</p>
        )}
      </div>
    </section>
  )
}
