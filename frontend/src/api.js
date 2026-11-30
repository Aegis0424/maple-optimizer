const TOKEN_KEY = 'mo_admin_token'

export function getAdminToken() {
  try {
    return localStorage.getItem(TOKEN_KEY) || ''
  } catch {
    return ''
  }
}

export function setAdminToken(t) {
  try {
    if (t) localStorage.setItem(TOKEN_KEY, t)
    else localStorage.removeItem(TOKEN_KEY)
  } catch {
    // 저장소를 쓸 수 없는 환경
  }
}

async function request(path, { method = 'GET', body, admin = false, form } = {}) {
  const headers = {}
  if (admin) headers['X-Admin-Token'] = getAdminToken()
  let payload
  if (form) {
    payload = form
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const res = await fetch(path, { method, headers, body: payload })
  const text = await res.text()
  let data = null
  try {
    data = text ? JSON.parse(text) : null
  } catch {
    data = text
  }
  if (!res.ok) {
    const msg = (data && data.message) || `요청 실패 (${res.status})`
    const err = new Error(msg)
    err.status = res.status
    throw err
  }
  return data
}

export const api = {
  summary: (name, preset, refresh) =>
    request(`/api/characters/${encodeURIComponent(name)}/summary?${new URLSearchParams({
      ...(preset ? { preset } : {}),
      refresh: refresh ? 'true' : 'false'
    })}`),
  raw: (name, endpoint) =>
    request(`/api/characters/${encodeURIComponent(name)}/raw?endpoint=${encodeURIComponent(endpoint)}`),
  anchor: (name) => request(`/api/characters/${encodeURIComponent(name)}/anchor`),
  saveAnchor: (name, siteHwansan) =>
    request(`/api/characters/${encodeURIComponent(name)}/anchor`, { method: 'PUT', body: { siteHwansan } }),
  deleteAnchor: (name) => request(`/api/characters/${encodeURIComponent(name)}/anchor`, { method: 'DELETE' }),
  bosses: () => request('/api/bosses'),
  recommend: (body) => request('/api/recommend', { method: 'POST', body }),
  publicSettings: () => request('/api/public/settings'),
  listings: (slot, setName) =>
    request(`/api/listings?${new URLSearchParams({ ...(slot ? { slot } : {}), ...(setName ? { setName } : {}) })}`),
  radianceMarket: () => request('/api/radiance/listings'),
  addWatch: (body) => request('/api/radiance/watch', { method: 'POST', body }),
  watch: (token) => request(`/api/radiance/watch/${encodeURIComponent(token)}`),
  setWatchActive: (token, active) => request(`/api/radiance/watch/${encodeURIComponent(token)}`, { method: 'PUT', body: { active } }),
  deleteWatch: (token) => request(`/api/radiance/watch/${encodeURIComponent(token)}`, { method: 'DELETE' }),

  modes: () => request('/api/modes'),
  admin: {
    ping: () => request('/api/admin/ping', { admin: true }),
    settings: () => request('/api/admin/settings', { admin: true }),
    putSettings: (body) => request('/api/admin/settings', { method: 'PUT', body, admin: true }),
    uploadPopup: (file) => {
      const f = new FormData()
      f.append('file', file)
      return request('/api/admin/popup-image', { method: 'POST', form: f, admin: true })
    },
    uploadListings: (file) => {
      const f = new FormData()
      f.append('file', file)
      return request('/api/admin/listings/upload', { method: 'POST', form: f, admin: true })
    },
    listings: (week) => request(`/api/admin/listings${week ? `?week=${week}` : ''}`, { admin: true }),
    deleteListing: (id) => request(`/api/admin/listings/${id}`, { method: 'DELETE', admin: true }),
    deleteDemo: () => request('/api/admin/demo', { method: 'DELETE', admin: true }),
    putMaterial: (body) => request('/api/admin/materials', { method: 'PUT', body, admin: true }),
    createBoss: (body) => request('/api/admin/bosses', { method: 'POST', body, admin: true }),
    updateBoss: (id, body) => request(`/api/admin/bosses/${id}`, { method: 'PUT', body, admin: true }),
    deleteBoss: (id) => request(`/api/admin/bosses/${id}`, { method: 'DELETE', admin: true }),
    addSample: (body) => request('/api/admin/calibration', { method: 'POST', body, admin: true }),
    samples: () => request('/api/admin/calibration', { admin: true }),
    deleteSample: (id) => request(`/api/admin/calibration/${id}`, { method: 'DELETE', admin: true }),
    applyCalibration: () => request('/api/admin/calibration/apply', { method: 'POST', admin: true }),
    starforce: () => request('/api/admin/starforce', { admin: true }),
    putStarforce: (rows) => request('/api/admin/starforce', { method: 'PUT', body: rows, admin: true }),
    hexa: () => request('/api/admin/hexa', { admin: true }),
    putHexa: (body) => request('/api/admin/hexa', { method: 'PUT', body, admin: true }),
    bossCut: () => request('/api/admin/bosscut', { admin: true }),
    uploadBossCut: (files) => {
      const f = new FormData()
      files.forEach((x) => f.append('files', x))
      return request('/api/admin/bosscut/upload', { method: 'POST', form: f, admin: true })
    },
    refitBossCut: () => request('/api/admin/bosscut/refit', { method: 'POST', admin: true }),
    calibrateBossCut: () => request('/api/admin/bosscut/calibrate', { method: 'POST', admin: true }),
    deleteBossCut: (nick) => request(`/api/admin/bosscut/${encodeURIComponent(nick)}`, { method: 'DELETE', admin: true }),
    sundayStatus: (refresh) => request(`/api/admin/sunday-status${refresh ? '?refresh=true' : ''}`, { admin: true }),
    radianceWatches: () => request('/api/admin/radiance', { admin: true }),
    radianceRun: () => request('/api/admin/radiance/run', { method: 'POST', admin: true }),
    deleteHexa: (job) => request(`/api/admin/hexa/${encodeURIComponent(job)}`, { method: 'DELETE', admin: true })
  }
}

export function formatMeso(n) {
  if (n === null || n === undefined || Number.isNaN(n)) return '-'
  const v = Number(n)
  if (Math.abs(v) >= 1e8) return `${(v / 1e8).toFixed(v >= 1e10 ? 0 : 1)}억`
  if (Math.abs(v) >= 1e4) return `${Math.round(v / 1e4).toLocaleString()}만`
  return v.toLocaleString()
}

export function formatNumber(n) {
  if (n === null || n === undefined) return '-'
  return Number(n).toLocaleString()
}
