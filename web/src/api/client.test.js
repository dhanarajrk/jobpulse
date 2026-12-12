import { afterEach, describe, expect, it, vi } from 'vitest'
import { getProfile, LOGIN_URL, tailoredDownloadUrl, tailorJob, updateTailored } from './client'

function response(status, body) {
  return {
    status,
    ok: status >= 200 && status < 300,
    json: async () => body,
  }
}

/** Answers by call order: profile 401, refresh, then whatever the test queues next. */
function stubFetch(queue) {
  const fetchMock = vi.fn(async () => queue.shift())
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('client auth behaviour', () => {
  it('exports the server login URL', () => {
    expect(LOGIN_URL).toBe('/api/auth/login/google')
  })

  it('silently refreshes once on 401 and retries the request', async () => {
    const fetchMock = stubFetch([
      response(401, { title: 'Unauthorized' }),
      response(204, null),
      response(200, { id: 'p1' }),
    ])

    await expect(getProfile('p1')).resolves.toEqual({ id: 'p1' })

    expect(fetchMock).toHaveBeenCalledTimes(3)
    expect(fetchMock.mock.calls[1][0]).toBe('/api/auth/refresh')
    expect(fetchMock.mock.calls[1][1].headers['X-Requested-By']).toBe('job-finder')
    expect(fetchMock.mock.calls[2][0]).toBe('/api/profiles/p1')
  })

  it('gives up after one silent refresh when the refresh also fails', async () => {
    // jsdom cannot spy on location.assign, so assert the observable parts:
    // one refresh attempt, no retry loop, and the original 401 surfaces
    // (the client then assigns /login; the route guard test covers the UI).
    const fetchMock = stubFetch([
      response(401, { title: 'Unauthorized' }),
      response(401, { title: 'Unauthorized' }),
    ])

    await expect(getProfile('p1')).rejects.toThrow('Unauthorized')
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('posts tailor only when called, with regenerate as an explicit flag', async () => {
    const fetchMock = stubFetch([response(200, { tailorId: 't1' }), response(200, { tailorId: 't1' })])

    await tailorJob('s1', 'job/1')
    await tailorJob('s1', 'job/1', { regenerate: true })

    expect(fetchMock.mock.calls[0][0]).toBe('/api/searches/s1/jobs/job%2F1/tailor')
    expect(fetchMock.mock.calls[0][1].method).toBe('POST')
    expect(fetchMock.mock.calls[0][1].headers['X-Requested-By']).toBe('job-finder')
    expect(fetchMock.mock.calls[1][0]).toBe('/api/searches/s1/jobs/job%2F1/tailor?regenerate=true')
  })

  it('puts tailored edits and builds download URLs', async () => {
    const fetchMock = stubFetch([response(200, { tailorId: 't1' })])
    const edited = { tailorId: 't1', resume: { headline: 'New' } }

    await updateTailored('t1', edited)

    expect(fetchMock.mock.calls[0][0]).toBe('/api/tailored/t1')
    expect(fetchMock.mock.calls[0][1].method).toBe('PUT')
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual(edited)
    expect(tailoredDownloadUrl('t1', 'pdf')).toBe('/api/tailored/t1/resume.pdf')
    expect(tailoredDownloadUrl('t1', 'docx')).toBe('/api/tailored/t1/resume.docx')
  })
})
