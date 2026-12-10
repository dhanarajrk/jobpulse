import { afterEach, describe, expect, it, vi } from 'vitest'
import { getProfile, LOGIN_URL } from './client'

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
})
