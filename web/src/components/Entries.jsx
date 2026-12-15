import { PlusIcon, TrashIcon } from './ActionIcons'

function Field({ label, value, onChange, placeholder, type = 'text', valueClassName = '' }) {
  return (
    <label className="block text-sm">
      <span className="mb-1 block font-medium text-slate-700">{label}</span>
      <input
        type={type}
        value={value ?? ''}
        placeholder={placeholder}
        onChange={(e) => onChange(e.target.value)}
        className={`w-full rounded border border-slate-300 px-3 py-2 ${valueClassName}`}
      />
    </label>
  )
}

function BulletsField({ bullets, onChange }) {
  return (
    <label className="block text-sm">
      <span className="mb-1 block font-medium text-slate-700">Bullets (one per line)</span>
      <textarea
        rows={3}
        value={(bullets ?? []).join('\n')}
        onChange={(e) => onChange(e.target.value.split('\n'))}
        className="w-full rounded border border-slate-300 px-3 py-2"
      />
    </label>
  )
}

function Entry({ children, onRemove }) {
  return (
    <li className="glass-nested space-y-3">
      {children}
      <div className="flex justify-end">
        <button type="button" onClick={onRemove} className="btn-danger-ghost">
          <TrashIcon />
          Remove entry
        </button>
      </div>
    </li>
  )
}

export function WorkHistoryEditor({ entries, onChange }) {
  const update = (index, patch) =>
    onChange(entries.map((entry, i) => (i === index ? { ...entry, ...patch } : entry)))

  return (
    <div className="space-y-3">
      <ul className="space-y-3">
        {entries.map((entry, index) => (
          <Entry key={index} onRemove={() => onChange(entries.filter((_, i) => i !== index))}>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field
                label="Job title"
                value={entry.title}
                valueClassName="profile-entry-title-value"
                onChange={(v) => update(index, { title: v })}
              />
              <Field label="Company" value={entry.company} onChange={(v) => update(index, { company: v })} />
              <Field
                label="Start date"
                value={entry.startDate}
                placeholder="YYYY-MM"
                onChange={(v) => update(index, { startDate: v })}
              />
              <Field
                label="End date"
                value={entry.endDate}
                placeholder="YYYY-MM or present"
                onChange={(v) => update(index, { endDate: v })}
              />
            </div>
            <BulletsField bullets={entry.bullets} onChange={(v) => update(index, { bullets: v })} />
          </Entry>
        ))}
      </ul>
      <button
        type="button"
        onClick={() =>
          onChange([...entries, { title: '', company: '', startDate: '', endDate: '', months: 0, bullets: [] }])
        }
        className="btn-add"
      >
        <PlusIcon />
        Add experience
      </button>
    </div>
  )
}

export function ProjectsEditor({ entries, onChange }) {
  const update = (index, patch) =>
    onChange(entries.map((entry, i) => (i === index ? { ...entry, ...patch } : entry)))

  return (
    <div className="space-y-3">
      <ul className="space-y-3">
        {entries.map((entry, index) => (
          <Entry key={index} onRemove={() => onChange(entries.filter((_, i) => i !== index))}>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field
                label="Project name"
                value={entry.name}
                onChange={(v) => update(index, { name: v })}
                valueClassName="profile-entry-title-value"
              />
              <Field
                label="Tech stack (comma separated)"
                value={(entry.techStack ?? []).join(', ')}
                onChange={(v) =>
                  update(index, { techStack: v.split(',').map((item) => item.trim()).filter(Boolean) })
                }
              />
            </div>
            <Field label="Summary" value={entry.summary} onChange={(v) => update(index, { summary: v })} />
            <BulletsField bullets={entry.bullets} onChange={(v) => update(index, { bullets: v })} />
          </Entry>
        ))}
      </ul>
      <button
        type="button"
        onClick={() => onChange([...entries, { name: '', techStack: [], summary: '', bullets: [] }])}
        className="btn-add"
      >
        <PlusIcon />
        Add project
      </button>
    </div>
  )
}

export function EducationEditor({ entries, onChange }) {
  const update = (index, patch) =>
    onChange(entries.map((entry, i) => (i === index ? { ...entry, ...patch } : entry)))

  const number = (value) => (value === '' ? null : Number(value))

  return (
    <div className="space-y-3">
      <ul className="space-y-3">
        {entries.map((entry, index) => (
          <Entry key={index} onRemove={() => onChange(entries.filter((_, i) => i !== index))}>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field
                label="Degree"
                value={entry.degree}
                onChange={(v) => update(index, { degree: v })}
                valueClassName="profile-entry-title-value"
              />
              <Field
                label="Institution"
                value={entry.institution}
                onChange={(v) => update(index, { institution: v })}
              />
              <Field
                label="Start year"
                value={entry.startYear}
                type="number"
                onChange={(v) => update(index, { startYear: number(v) })}
              />
              <Field
                label="End year"
                value={entry.endYear}
                type="number"
                onChange={(v) => update(index, { endYear: number(v) })}
              />
            </div>
          </Entry>
        ))}
      </ul>
      <button
        type="button"
        onClick={() => onChange([...entries, { degree: '', institution: '', startYear: null, endYear: null }])}
        className="btn-add"
      >
        <PlusIcon />
        Add education
      </button>
    </div>
  )
}
