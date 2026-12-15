import { useState } from 'react'

export default function StringChips({ label, values, onChange, placeholder }) {
  const [value, setValue] = useState('')

  const add = () => {
    const trimmed = value.trim()
    if (!trimmed) return
    if (!values.includes(trimmed)) onChange([...values, trimmed])
    setValue('')
  }

  return (
    <div className="space-y-2">
      <span className="profile-field-label">{label}</span>
      <div className="flex gap-2">
        <input
          aria-label={`Add ${label.toLowerCase()}`}
          value={value}
          onChange={(e) => setValue(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && add()}
          placeholder={placeholder}
          className="flex-1"
        />
        <button type="button" onClick={add} className="glass-primary">
          Add
        </button>
      </div>
      <ul className="flex flex-wrap gap-2">
        {values.map((item) => (
          <li
            key={item}
            className="glass-chip flex items-center gap-1"
          >
            <span>{item}</span>
            <button
              type="button"
              aria-label={`Remove ${item}`}
              onClick={() => onChange(values.filter((entry) => entry !== item))}
              className="px-1 text-slate-500 hover:text-red-600"
            >
              ×
            </button>
          </li>
        ))}
      </ul>
    </div>
  )
}
