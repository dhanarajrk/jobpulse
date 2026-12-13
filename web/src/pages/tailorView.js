// Pure helpers for the tailor panel: verdict labels, the ATS plain-text preview, metric prompts.

export function verdictLabel(verdict) {
  return { APPLY: 'Apply', APPLY_WITH_CHANGES: 'Apply with changes', SKIP: 'Skip' }[verdict] ?? verdict ?? ''
}

function years(entry) {
  const parts = [entry.startYear, entry.endYear].filter((v) => v !== null && v !== undefined && v !== '')
  return parts.join(' - ')
}

/** Plain-text resume in Format 4 reading order — the "how an ATS reads it" preview. */
export function atsPreview(resume) {
  if (!resume) return ''
  const lines = []
  if (resume.headline) lines.push(resume.headline)
  if (resume.summary) lines.push('', 'SUMMARY', resume.summary)
  const skills = (resume.skills ?? []).filter((g) => (g.items ?? []).some(Boolean))
  if (skills.length) {
    lines.push('', 'SKILLS')
    for (const group of skills) lines.push(`${group.group}: ${(group.items ?? []).filter(Boolean).join(', ')}`)
  }
  const experience = (resume.experience ?? []).filter((e) => e.title || e.company)
  if (experience.length) {
    lines.push('', 'EXPERIENCE')
    for (const entry of experience) {
      const head = [entry.company, entry.title, [entry.start, entry.end].filter(Boolean).join(' - ')]
        .filter(Boolean)
        .join(' | ')
      if (head) lines.push(head)
      for (const bullet of (entry.bullets ?? []).filter(Boolean)) lines.push(`• ${bullet}`)
    }
  }
  const projects = (resume.projects ?? []).filter((p) => p.name)
  if (projects.length) {
    lines.push('', 'PROJECTS')
    for (const entry of projects) {
      lines.push([entry.name, (entry.techStack ?? []).filter(Boolean).join(', '), entry.dates,
        (entry.links ?? []).filter(Boolean).join(', ')].filter(Boolean).join(' | '))
      for (const bullet of (entry.bullets ?? []).filter(Boolean)) lines.push(`• ${bullet}`)
    }
  }
  const education = (resume.education ?? []).filter((e) => e.degree || e.institution)
  if (education.length) {
    lines.push('', 'EDUCATION')
    for (const entry of education) {
      lines.push([entry.degree, entry.institution, years(entry)].filter(Boolean).join(' | '))
    }
  }
  return lines.join('\n')
}

/**
 * Prompts for one bullet. The backend keys a suggestion by section + entry name + bullet text
 * (see TailorPostProcessor); the spec example uses numeric entry/bullet indexes, so accept both.
 */
export function suggestionsForBullet(suggestions, section, entryIndex, entryName, bulletIndex, bulletText) {
  return (suggestions ?? []).filter((s) => {
    if (s.section && s.section !== section) return false
    const bullet = s.bullet
    const bulletOk =
      bullet === null || bullet === undefined || bullet === '' ||
      String(bullet) === bulletText ||
      (Number.isInteger(Number(bullet)) && String(Number(bullet)) === String(bullet) && Number(bullet) === bulletIndex)
    if (!bulletOk) return false
    const entry = s.entry
    return (
      entry === null || entry === undefined || entry === '' ||
      String(entry) === entryName ||
      (Number.isInteger(Number(entry)) && String(Number(entry)) === String(entry) && Number(entry) === entryIndex)
    )
  })
}
