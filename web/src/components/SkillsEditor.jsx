import { useState } from 'react'

export const LEVELS = ['beginner', 'intermediate', 'advanced']

export default function SkillsEditor({ skills, onChange }) {
  const [name, setName] = useState('')

  const add = () => {
    const value = name.trim()
    if (!value) return
    if (skills.some((skill) => skill.name.toLowerCase() === value.toLowerCase())) {
      setName('')
      return
    }
    onChange([...skills, { name: value, category: 'concept', level: 'beginner', evidence: '' }])
    setName('')
  }

  const remove = (index) => onChange(skills.filter((_, i) => i !== index))
  const setLevel = (index, level) =>
    onChange(skills.map((skill, i) => (i === index ? { ...skill, level } : skill)))

  return (
    <div className="space-y-2">
      <div className="flex gap-2">
        <input
          aria-label="Add a skill"
          value={name}
          onChange={(e) => setName(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && add()}
          placeholder="e.g. React"
          className="flex-1 rounded border border-slate-300 px-3 py-2"
        />
        <button type="button" onClick={add} className="rounded bg-slate-800 px-4 py-2 text-white">
          Add
        </button>
      </div>
      <ul className="flex flex-wrap gap-2">
        {skills.map((skill, index) => (
          <li
            key={`${skill.name}-${index}`}
            className="flex items-center gap-2 rounded-full border border-slate-200 bg-white py-1 pl-3 pr-1"
          >
            <span>{skill.name}</span>
            <select
              aria-label={`Level for ${skill.name}`}
              value={skill.level}
              onChange={(e) => setLevel(index, e.target.value)}
              className="rounded border border-slate-200 bg-slate-50 px-1 py-0.5 text-sm"
            >
              {LEVELS.map((level) => (
                <option key={level} value={level}>
                  {level}
                </option>
              ))}
            </select>
            <button
              type="button"
              aria-label={`Remove ${skill.name}`}
              onClick={() => remove(index)}
              className="rounded-full px-2 text-slate-500 hover:text-red-600"
            >
              ×
            </button>
          </li>
        ))}
      </ul>
    </div>
  )
}
