import { describe, expect, it } from 'vitest'
import { applyResultsView, portalLinks, sourceTag } from './resultsView'

describe('sourceTag', () => {
  it('labels known boards by domain', () => {
    expect(sourceTag({ applyUrl: 'https://job-boards.greenhouse.io/mongodb/jobs/1' })).toBe('Greenhouse')
    expect(sourceTag({ applyUrl: 'https://jobs.lever.co/acme/1' })).toBe('Lever')
    expect(sourceTag({ applyUrl: 'https://jobs.ashbyhq.com/linear/abc' })).toBe('Ashby')
    expect(sourceTag({ applyUrl: 'https://www.adzuna.in/jobs/1' })).toBe('Adzuna')
  })

  it('falls back to the host, then the source id', () => {
    expect(sourceTag({ applyUrl: 'https://careers.example.com/j/1' })).toBe('careers.example.com')
    expect(sourceTag({ applyUrl: 'not a url', source: 'greenhouse' })).toBe('Greenhouse')
    expect(sourceTag({ source: 'lever' })).toBe('Lever')
    expect(sourceTag({})).toBe('Unknown source')
  })
})

describe('applyResultsView freshness', () => {
  const now = Date.parse('2026-12-13T00:00:00Z')
  const oldJob = { id: 'x', score: 90, postedAt: '2025-01-01T00:00:00Z' }

  it("treats '0' as any age", () => {
    expect(applyResultsView([oldJob], { freshnessDays: '0', minScore: 0 }, now)).toHaveLength(1)
    expect(applyResultsView([oldJob], { freshnessDays: '7', minScore: 0 }, now)).toHaveLength(0)
  })
})

describe('portalLinks', () => {
  const job = { title: 'Senior Java Developer', city: 'Bengaluru', state: 'Karnataka' }

  it('builds Naukri/LinkedIn/Indeed/Foundit searches for the exact title', () => {
    const links = portalLinks(job, '7')
    expect(links.map((l) => l.name)).toEqual(['Naukri', 'LinkedIn', 'Indeed', 'Foundit'])
    expect(links[0].url).toContain('naukri.com/senior-java-developer-jobs')
    expect(links[0].url).toContain('k=Senior%20Java%20Developer')
    expect(links[0].url).toContain('l=Bengaluru')
    expect(links[0].url).toContain('jobAge=7')
    expect(links[1].url).toContain('linkedin.com/jobs/search/')
    expect(links[1].url).toContain('f_TPR=r604800')
    expect(links[2].url).toContain('indeed.co.in/jobs')
    expect(links[3].url).toContain('foundit.in/srp/results')
  })

  it('omits the freshness params for Any age (0)', () => {
    const links = portalLinks(job, '0')
    expect(links[0].url).not.toContain('jobAge')
    expect(links[1].url).not.toContain('f_TPR')
  })

  it('returns nothing without a title', () => {
    expect(portalLinks({}, '7')).toEqual([])
    expect(portalLinks(null, '7')).toEqual([])
  })
})
