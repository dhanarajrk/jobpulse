import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { getProfile, updateProfile } from '../api/client'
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

export default function ProfilePage() {
  const { id } = useParams()
  const [profile, setProfile] = useState(null)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    let active = true
    getProfile(id)
      .then((loaded) => active && setProfile({ ...loaded, country: loaded.country ?? 'IN' }))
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

  const states = STATES[profile.country] ?? []
  const stateOptions = profile.state && !states.includes(profile.state) ? [...states, profile.state] : states

  const changeCountry = (country) => {
    const nextStates = STATES[country] ?? []
    set({ country, state: nextStates.includes(profile.state) ? profile.state : '' })
  }

  return (
    <main className="mx-auto max-w-3xl space-y-6 p-8">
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
            disabled
            title="Job search arrives in a later step"
            className="cursor-not-allowed rounded bg-slate-300 px-4 py-2 text-slate-600"
          >
            Find jobs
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
