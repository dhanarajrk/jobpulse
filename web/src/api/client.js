const BASE = import.meta.env.VITE_API_URL ?? '/api'

export const LOGIN_URL = `${BASE}/auth/login/google`

function send(path, options = {}) {
  return fetch(`${BASE}${path}`, {
    credentials: 'include',
    ...options,
    headers: {
      'X-Requested-By': 'job-finder',
      ...(options.body ? { 'Content-Type': 'application/json' } : {}),
      ...options.headers,
    },
  })
}

/** One silent refresh; true when a fresh access cookie was issued. */
export async function refreshAccess() {
  try {
    const response = await send('/auth/refresh', { method: 'POST' })
    return response.ok
  } catch {
    return false
  }
}

async function request(path, options = {}, retried = false) {
  const response = await send(path, options)
  if (response.status === 401 && !retried && !path.startsWith('/auth/')) {
    if (await refreshAccess()) {
      return request(path, options, true)
    }
    window.location.assign('/login')
  }
  if (!response.ok) {
    throw new Error(await problemDetail(response))
  }
  return response.status === 204 ? null : response.json()
}

async function problemDetail(response) {
  try {
    const body = await response.json()
    return body.detail || body.title || `Request failed (${response.status})`
  } catch {
    return `Request failed (${response.status})`
  }
}

export function getMe() {
  return request('/me')
}

export function logout() {
  return request('/auth/logout', { method: 'POST' })
}

export function deleteMe() {
  return request('/me', { method: 'DELETE' })
}

export function getProfile(id) {
  return request(`/profiles/${id}`)
}

/** Which AI providers/models the server will try for parsing (names only, never keys). */
export function getResumeAiStatus() {
  return request('/resumes/ai-status')
}

export function updateProfile(id, profile) {
  return request(`/profiles/${id}`, { method: 'PUT', body: JSON.stringify(profile) })
}

export function createSearch(payload) {
  return request('/searches', { method: 'POST', body: JSON.stringify(payload) })
}

export function createSavedSearch(payload) {
  return request('/saved-searches', { method: 'POST', body: JSON.stringify(payload) })
}

export function getSavedSearches() {
  return request('/saved-searches')
}

export function updateSavedSearch(id, patch) {
  return request(`/saved-searches/${id}`, { method: 'PATCH', body: JSON.stringify(patch) })
}

export function deleteSavedSearch(id) {
  return request(`/saved-searches/${id}`, { method: 'DELETE' })
}

export function createApplication(payload) {
  return request('/applications', { method: 'POST', body: JSON.stringify(payload) })
}

export function getApplications(page = 0, size = 10) {
  return request(`/applications?page=${page}&size=${size}`)
}

export function updateApplicationStatus(id, status) {
  return request(`/applications/${id}`, { method: 'PATCH', body: JSON.stringify({ status }) })
}

export function deleteApplication(id) {
  return request(`/applications/${id}`, { method: 'DELETE' })
}

export function getSearchResults(searchId) {
  return request(`/searches/${searchId}/results`)
}

export function getDeepLinks(searchId) {
  return request(`/searches/${searchId}/deeplinks`)
}

export function searchStreamUrl(searchId) {
  return `${BASE}/searches/${searchId}/stream`
}

/** The only tailor trigger (spec 14.1): call this from the button click, never automatically. */
export function tailorJob(searchId, jobId, { regenerate = false, signal } = {}) {
  const query = regenerate ? '?regenerate=true' : ''
  return request(`/searches/${searchId}/jobs/${encodeURIComponent(jobId)}/tailor${query}`, { method: 'POST', signal })
}

/** Label of the tailor model currently running ("" when idle), for live polling while a tailor call is in flight. */
export function getTailorStatus() {
  return request('/tailor/status')
}

/** Store the user's edits to a tailored resume (spec 14.9). */
export function updateTailored(tailorId, tailored) {
  return request(`/tailored/${tailorId}`, { method: 'PUT', body: JSON.stringify(tailored) })
}

export function tailoredDownloadUrl(tailorId, format) {
  return `${BASE}/tailored/${tailorId}/resume.${format}`
}

/** XHR because fetch cannot report upload progress. */
export function uploadResume(file, onProgress) {
  return new Promise((resolve, reject) => {
    const attempt = (retried) => {
      const form = new FormData()
      form.append('file', file)
      const xhr = new XMLHttpRequest()
      xhr.open('POST', `${BASE}/resumes`)
      xhr.withCredentials = true
      xhr.setRequestHeader('X-Requested-By', 'job-finder')
      xhr.upload.onprogress = (event) => {
        if (event.lengthComputable) onProgress(Math.round((event.loaded / event.total) * 100))
      }
      xhr.onload = async () => {
        if (xhr.status === 401 && !retried) {
          if (await refreshAccess()) {
            attempt(true)
          } else {
            window.location.assign('/login')
            reject(new Error(parseProblem(xhr)))
          }
          return
        }
        if (xhr.status >= 200 && xhr.status < 300) {
          resolve(JSON.parse(xhr.responseText))
        } else {
          reject(new Error(parseProblem(xhr)))
        }
      }
      xhr.onerror = () => reject(new Error('The upload failed. Check your connection and try again.'))
      xhr.send(form)
    }
    attempt(false)
  })
}

function parseProblem(xhr) {
  try {
    const body = JSON.parse(xhr.responseText)
    return body.detail || body.title || `Upload failed (${xhr.status})`
  } catch {
    return `Upload failed (${xhr.status})`
  }
}
