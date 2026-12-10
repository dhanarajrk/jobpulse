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
      <span className="block text-sm font-medium text-slate-700">{label}</span>
      <div className="flex gap-2">
        <input
          aria-label={`Add ${label.toLowerCase()}`}
          value={value}
          onChange={(e) => setValue(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && add()}
          placeholder={placeholder}
          className="flex-1 rounded border border-slate-300 px-3 py-2"
        />
        <button type="button" onClick={add} className="rounded bg-slate-800 px-4 py-2 text-white">
          Add
        </button>
      </div>
      <ul className="flex flex-wrap gap-2">
        {values.map((item) => (
          <li
            key={item}
            className="flex items-center gap-1 rounded-full border border-slate-200 bg-white py-1 pl-3 pr-2"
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
