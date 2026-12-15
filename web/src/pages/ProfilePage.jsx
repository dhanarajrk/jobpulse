import { useEffect, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router-dom'
import { createSearch, getProfile, updateProfile } from '../api/client'
import { COUNTRIES, STATES } from '../constants/locations'
import SkillsEditor from '../components/SkillsEditor'
import StringChips from '../components/StringChips'
import ContactFields from '../components/ContactFields'
import { EducationEditor, ProjectsEditor, WorkHistoryEditor } from '../components/Entries'

function Section({ title, children }) {
  return (
    <section className="space-y-4 rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
      <h2 className="text-lg font-semibold">{title}</h2>
      {children}
    </section>
  )
}

const SOURCE_OPTIONS = [
  { id: 'greenhouse', label: 'Greenhouse' },
  { id: 'lever', label: 'Lever' },
  { id: 'ashby', label: 'Ashby' },
  { id: 'adzuna', label: 'Adzuna' },
  { id: 'jsearch', label: 'JSearch' },
]

export default function ProfilePage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const parsedBy = useLocation().state?.parsedBy
  const [profile, setProfile] = useState(null)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [saving, setSaving] = useState(false)
  const [searching, setSearching] = useState(false)
  const [form, setForm] = useState({
    maxAgeDays: 7,
    country: 'IN',
    state: '',
    scope: 'country',
    remoteOk: false,
    includeGlobalRemote: false,
    includeSeniorRoles: false,
    sources: SOURCE_OPTIONS.map((s) => s.id),
  })

  useEffect(() => {
    let active = true
    getProfile(id)
      .then((loaded) => {
        if (!active) return
        setProfile({ ...loaded, country: loaded.country ?? 'IN' })
        setForm((current) => ({
          ...current,
          country: loaded.country ?? 'IN',
          state: loaded.state ?? '',
        }))
      })
      .catch((e) => active && setError(e.message))
    return () => {
      active = false
    }
  }, [id])

  if (error) {
    return (
      <main className="mx-auto max-w-3xl p-8">
        <p role="alert" className="rounded border border-red-200 bg-red-50 p-3 text-red-700">
          {error}
        </p>
      </main>
    )
  }

  if (!profile) {
    return <main className="mx-auto max-w-3xl p-8 text-slate-600">Loading profile…</main>
  }

  const set = (patch) => {
    setProfile((current) => ({ ...current, ...patch }))
    setNotice('')
  }

  const save = async () => {
    setSaving(true)
    setError('')
    try {
      const saved = await updateProfile(id, profile)
      setProfile(saved)
      setNotice('Saved')
    } catch (e) {
      setError(e.message)
    } finally {
      setSaving(false)
    }
  }

  const setFormValue = (patch) => setForm((current) => ({ ...current, ...patch }))

  /** Save the edited profile first, then search with the saved version (spec 11). */
  const findJobs = async () => {
    setSearching(true)
    setError('')
    try {
      const saved = await updateProfile(id, profile)
      setProfile(saved)
      const { searchId } = await createSearch({
        profileId: id,
        maxAgeDays: Number(form.maxAgeDays),
        country: form.country,
        state: form.state || undefined,
        locations:
          form.scope === 'city'
            ? (saved.preferredLocations ?? []).filter((v) => v.toLowerCase() !== 'remote')
            : undefined,
        scope: form.scope,
        remoteOk: form.remoteOk,
        includeGlobalRemote: form.includeGlobalRemote,
        includeSeniorRoles: form.includeSeniorRoles,
        refresh: false,
        sources: form.sources,
      })
      navigate(`/results/${searchId}`)
    } catch (e) {
      setError(e.message)
    } finally {
      setSearching(false)
    }
  }

  const states = STATES[profile.country] ?? []
  const stateOptions = profile.state && !states.includes(profile.state) ? [...states, profile.state] : states

  const changeCountry = (country) => {
    const nextStates = STATES[country] ?? []
    set({ country, state: nextStates.includes(profile.state) ? profile.state : '' })
  }

  return (
    <main className="mx-auto max-w-3xl space-y-6 p-8">
      {parsedBy && (
        <p className="rounded bg-slate-100 px-3 py-2 text-sm text-slate-700">Parsed by {parsedBy}</p>
      )}
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">Review your profile</h1>
        <div className="flex items-center gap-3">
          {notice && <span className="text-sm text-green-700">{notice}</span>}
          <button
            type="button"
            onClick={save}
            disabled={saving}
            className="rounded bg-slate-800 px-4 py-2 text-white disabled:opacity-50"
          >
            {saving ? 'Saving…' : 'Save changes'}
          </button>
          <button
            type="button"
            onClick={findJobs}
            disabled={searching}
            className="rounded bg-green-700 px-4 py-2 text-white disabled:opacity-50"
          >
            {searching ? 'Starting search…' : 'Find jobs'}
          </button>
        </div>
      </header>

      <Section title="Skills">
        <SkillsEditor skills={profile.skills ?? []} onChange={(skills) => set({ skills })} />
      </Section>

      <Section title="What you are looking for">
        <StringChips
          label="Target titles"
          values={profile.targetTitles ?? []}
          onChange={(targetTitles) => set({ targetTitles })}
          placeholder="e.g. Java Backend Developer"
        />
        <StringChips
          label="Preferred cities"
          values={profile.preferredLocations ?? []}
          onChange={(preferredLocations) => set({ preferredLocations })}
          placeholder="e.g. Bengaluru"
        />
        <div className="grid gap-3 sm:grid-cols-3">
          <label className="block text-sm">
            <span className="mb-1 block font-medium text-slate-700">Country</span>
            <select
              value={profile.country ?? 'IN'}
              onChange={(e) => changeCountry(e.target.value)}
              className="w-full rounded border border-slate-300 px-3 py-2"
            >
              {COUNTRIES.map((country) => (
                <option key={country.code} value={country.code}>
                  {country.name}
                </option>
              ))}
            </select>
          </label>
          <label className="block text-sm">
            <span className="mb-1 block font-medium text-slate-700">State</span>
            <select
              value={profile.state ?? ''}
              onChange={(e) => set({ state: e.target.value })}
              className="w-full rounded border border-slate-300 px-3 py-2"
            >
              <option value="">Any</option>
              {stateOptions.map((state) => (
                <option key={state} value={state}>
                  {state}
                </option>
              ))}
            </select>
          </label>
          <label className="block text-sm">
            <span className="mb-1 block font-medium text-slate-700">Total experience (months)</span>
            <input
              type="number"
              min="0"
              value={profile.totalExperienceMonths ?? 0}
              onChange={(e) => set({ totalExperienceMonths: Number(e.target.value) })}
              className="w-full rounded border border-slate-300 px-3 py-2"
            />
          </label>
        </div>
      </Section>

      <Section title="Find jobs">
        <div className="grid gap-3 sm:grid-cols-3">
          <label className="block text-sm">
            <span className="mb-1 block font-medium text-slate-700">Freshness</span>
            <select
              value={form.maxAgeDays}
              onChange={(e) => setFormValue({ maxAgeDays: Number(e.target.value) })}
              className="w-full rounded border border-slate-300 px-3 py-2"
            >
              {[1, 3, 7, 14].map((days) => (
                <option key={days} value={days}>
                  Last {days} day{days > 1 ? 's' : ''}
                </option>
              ))}
            </select>
          </label>
          <label className="block text-sm">
            <span className="mb-1 block font-medium text-slate-700">Country</span>
            <select
              value={form.country}
              onChange={(e) =>
                setFormValue({ country: e.target.value, state: STATES[e.target.value]?.includes(form.state) ? form.state : '' })
              }
              className="w-full rounded border border-slate-300 px-3 py-2"
            >
              {COUNTRIES.map((country) => (
                <option key={country.code} value={country.code}>
                  {country.name}
                </option>
              ))}
            </select>
          </label>
          <label className="block text-sm">
            <span className="mb-1 block font-medium text-slate-700">State</span>
            <select
              value={form.state}
              onChange={(e) => setFormValue({ state: e.target.value })}
              className="w-full rounded border border-slate-300 px-3 py-2"
            >
              <option value="">Any</option>
              {(STATES[form.country] ?? []).map((state) => (
                <option key={state} value={state}>
                  {state}
                </option>
              ))}
            </select>
          </label>
        </div>
        <fieldset>
          <legend className="mb-1 text-sm font-medium text-slate-700">Location scope</legend>
          <div className="flex flex-wrap gap-4 text-sm">
            {[
              ['city', 'My city'],
              ['state', 'My state'],
              ['country', 'Whole country'],
            ].map(([value, label]) => (
              <label key={value} className="flex items-center gap-1.5">
                <input
                  type="radio"
                  name="scope"
                  value={value}
                  checked={form.scope === value}
                  onChange={(e) => setFormValue({ scope: e.target.value })}
                />
                {label}
              </label>
            ))}
          </div>
        </fieldset>
        <div className="flex flex-wrap gap-5 text-sm">
          <label className="flex items-center gap-1.5">
            <input
              type="checkbox"
              checked={form.remoteOk}
              onChange={(e) => setFormValue({ remoteOk: e.target.checked })}
            />
            Remote jobs are OK
          </label>
          <label className="flex items-center gap-1.5">
            <input
              type="checkbox"
              checked={form.includeGlobalRemote}
              onChange={(e) => setFormValue({ includeGlobalRemote: e.target.checked })}
            />
            Include worldwide remote
          </label>
          <label className="flex items-center gap-1.5">
            <input
              type="checkbox"
              checked={form.includeSeniorRoles}
              onChange={(e) => setFormValue({ includeSeniorRoles: e.target.checked })}
            />
            Include senior roles
          </label>
        </div>
        <div className="space-y-2">
          <p className="text-sm font-medium">Job sources</p>
          <div className="flex flex-wrap gap-5 text-sm">
            {SOURCE_OPTIONS.map((s) => (
              <label key={s.id} className="flex items-center gap-1.5">
                <input
                  type="checkbox"
                  checked={form.sources.includes(s.id)}
                  onChange={(e) =>
                    setFormValue({
                      sources: e.target.checked
                        ? [...form.sources, s.id]
                        : form.sources.filter((x) => x !== s.id),
                    })
                  }
                />
                {s.label}
              </label>
            ))}
          </div>
          <p className="text-xs text-slate-500">
            Unticked sources are skipped entirely (no request, no quota used). None ticked = search all.
          </p>
        </div>
        <p className="text-sm text-slate-500">
          Find jobs saves any edits above first, then searches with the saved profile.
        </p>
      </Section>

      <Section title="Experience">
        <WorkHistoryEditor
          entries={profile.workHistory ?? []}
          onChange={(workHistory) => set({ workHistory })}
        />
      </Section>

      <Section title="Projects">
        <ProjectsEditor entries={profile.projects ?? []} onChange={(projects) => set({ projects })} />
      </Section>

      <Section title="Education">
        <EducationEditor entries={profile.education ?? []} onChange={(education) => set({ education })} />
      </Section>

      <Section title="Contact details">
        <ContactFields
          fullName={profile.fullName}
          contact={profile.contact}
          onName={(fullName) => set({ fullName })}
          onContact={(contact) => set({ contact })}
        />
      </Section>
    </main>
  )
}
