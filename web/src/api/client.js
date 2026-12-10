const BASE = import.meta.env.VITE_API_URL ?? '/api'

async function request(path, options = {}) {
  const response = await fetch(`${BASE}${path}`, {
    credentials: 'include',
    ...options,
    headers: {
      'X-Requested-By': 'job-finder',
      ...(options.body ? { 'Content-Type': 'application/json' } : {}),
      ...options.headers,
    },
  })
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

export function getProfile(id) {
  return request(`/profiles/${id}`)
}

export function updateProfile(id, profile) {
  return request(`/profiles/${id}`, { method: 'PUT', body: JSON.stringify(profile) })
}

export function createSearch(payload) {
  return request('/searches', { method: 'POST', body: JSON.stringify(payload) })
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

/** XHR because fetch cannot report upload progress. */
export function uploadResume(file, onProgress) {
  return new Promise((resolve, reject) => {
    const form = new FormData()
    form.append('file', file)
    const xhr = new XMLHttpRequest()
    xhr.open('POST', `${BASE}/resumes`)
    xhr.withCredentials = true
    xhr.setRequestHeader('X-Requested-By', 'job-finder')
    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable) onProgress(Math.round((event.loaded / event.total) * 100))
    }
    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        resolve(JSON.parse(xhr.responseText))
      } else {
        reject(new Error(parseProblem(xhr)))
      }
    }
    xhr.onerror = () => reject(new Error('The upload failed. Check your connection and try again.'))
    xhr.send(form)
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
