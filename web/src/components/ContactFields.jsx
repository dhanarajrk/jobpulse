import { PlusIcon, TrashIcon } from './ActionIcons'

function TextField({ label, value, onChange, type = 'text' }) {
  return (
    <label className="block text-sm">
      <span className="mb-1 block font-medium text-slate-700">{label}</span>
      <input
        type={type}
        value={value ?? ''}
        onChange={(e) => onChange(e.target.value)}
        className="w-full"
      />
    </label>
  )
}

export default function ContactFields({ fullName, contact, onName, onContact }) {
  const value = contact ?? {}
  const links = value.links ?? []

  const update = (patch) => onContact({ ...value, ...patch })
  const updateLink = (index, patch) =>
    update({ links: links.map((link, i) => (i === index ? { ...link, ...patch } : link)) })

  return (
    <div className="space-y-4">
      <p className="text-sm text-slate-600">
        Used only in your downloaded resume. Never sent to AI.
      </p>
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Full name" value={fullName} onChange={onName} />
        <TextField
          label="Email"
          type="email"
          value={value.email}
          onChange={(v) => update({ email: v })}
        />
        <TextField label="Phone" value={value.phone} onChange={(v) => update({ phone: v })} />
        <TextField
          label="Location"
          value={value.location}
          onChange={(v) => update({ location: v })}
        />
      </div>
      <div className="space-y-2">
        <span className="block text-sm font-medium text-slate-700">Links</span>
        {links.map((link, index) => (
          <div key={index} className="grid gap-2 sm:grid-cols-[140px_1fr_auto]">
            <TextField
              label="Label"
              value={link.label}
              onChange={(v) => updateLink(index, { label: v })}
            />
            <TextField
              label="URL"
              value={link.url}
              onChange={(v) => updateLink(index, { url: v })}
            />
            <button
              type="button"
              aria-label="Remove link"
              onClick={() => update({ links: links.filter((_, i) => i !== index) })}
              className="btn-danger-ghost btn-danger-ghost-icon self-end"
            >
              <TrashIcon />
            </button>
          </div>
        ))}
        <button
          type="button"
          onClick={() => update({ links: [...links, { label: '', url: '' }] })}
          className="btn-add"
        >
          <PlusIcon />
          Add link
        </button>
      </div>
    </div>
  )
}
