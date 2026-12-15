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
          className="flex-1"
        />
        <button type="button" onClick={add} className="glass-primary">
          Add
        </button>
      </div>
      <ul className="flex flex-wrap gap-2">
        {skills.map((skill, index) => (
          <li key={`${skill.name}-${index}`} className="glass-chip flex items-center gap-2">
            <span>{skill.name}</span>
            <details className="skill-level-editor">
              <summary aria-label={`Change level for ${skill.name}`}>
                <span className="skill-level">{skill.level}</span>
              </summary>
              <select
                aria-label={`Level for ${skill.name}`}
                value={skill.level}
                onChange={(e) => setLevel(index, e.target.value)}
              >
                {LEVELS.map((level) => (
                  <option key={level} value={level}>
                    {level}
                  </option>
                ))}
              </select>
            </details>
            <button
              type="button"
              aria-label={`Remove ${skill.name}`}
              onClick={() => remove(index)}
              className="skill-remove"
            >
              ×
            </button>
          </li>
        ))}
      </ul>
    </div>
  )
}
