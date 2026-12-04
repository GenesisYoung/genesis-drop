import type {
  AuthResponse,
  DeviceResponse,
  PasskeyBoundResponse,
  TransferResponse,
  UserResponse,
} from '@/types/api'

const TOKEN_KEY = 'gd.token'
const DEVICE_KEY = 'gd.deviceId'

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY)
}

export function setToken(token: string | null) {
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
}

export function getStoredDeviceId(): string | null {
  return localStorage.getItem(DEVICE_KEY)
}

export function setStoredDeviceId(deviceId: string | null) {
  if (deviceId) localStorage.setItem(DEVICE_KEY, deviceId)
  else localStorage.removeItem(DEVICE_KEY)
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers)
  const token = getToken()
  if (token) headers.set('Authorization', `Bearer ${token}`)
  if (init.body && !(init.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }

  const res = await fetch(path, { ...init, headers })
  if (!res.ok) {
    let detail = res.statusText
    try {
      const problem = await res.json()
      detail = problem.detail || problem.message || detail
    } catch {
      /* ignore */
    }
    throw new Error(detail)
  }
  if (res.status === 204) return undefined as T
  const text = await res.text()
  return text ? (JSON.parse(text) as T) : (undefined as T)
}

export const api = {
  register(username: string, password: string) {
    return request<AuthResponse>('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify({ username, password }),
    })
  },
  login(username: string, password: string) {
    return request<AuthResponse>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify({ username, password }),
    })
  },
  me() {
    return request<UserResponse>('/api/auth/me')
  },
  listDevices() {
    return request<DeviceResponse[]>('/api/devices')
  },
  deleteDevice(deviceId: string) {
    return request<void>(`/api/devices/${deviceId}`, { method: 'DELETE' })
  },
  webauthnRegisterOptions() {
    return request<{ challenge: string; publicKey: Record<string, unknown> }>(
      '/api/webauthn/register/options',
      { method: 'POST' },
    )
  },
  webauthnRegister(body: {
    credential: unknown
    deviceName: string
    deviceType: number
  }) {
    return request<PasskeyBoundResponse>('/api/webauthn/register', {
      method: 'POST',
      body: JSON.stringify(body),
    })
  },
  webauthnAssertOptions() {
    return request<{ challenge: string; publicKey: Record<string, unknown> }>(
      '/api/webauthn/assert/options',
      { method: 'POST' },
    )
  },
  webauthnAssert(credential: unknown) {
    return request<PasskeyBoundResponse>('/api/webauthn/assert', {
      method: 'POST',
      body: JSON.stringify({ credential }),
    })
  },
  webauthnLoginOptions(username: string) {
    return request<{ challenge: string; publicKey: Record<string, unknown> }>(
      '/api/webauthn/login/options',
      { method: 'POST', body: JSON.stringify({ username }) },
    )
  },
  webauthnLogin(credential: unknown) {
    return request<PasskeyBoundResponse>('/api/webauthn/login', {
      method: 'POST',
      body: JSON.stringify({ credential }),
    })
  },
  transfer(fromDeviceId: string, toDeviceId: string, file: File) {
    const body = new FormData()
    body.append('fromDeviceId', fromDeviceId)
    body.append('toDeviceId', toDeviceId)
    body.append('file', file)
    return request<TransferResponse>('/api/transfers', { method: 'POST', body })
  },
  pending(deviceId: string) {
    return request<TransferResponse[]>(`/api/transfers/pending?deviceId=${encodeURIComponent(deviceId)}`)
  },
  history() {
    return request<TransferResponse[]>('/api/transfers/history')
  },
  deleteIncoming(incomingId: number) {
    return request<void>(`/api/transfers/incoming/${incomingId}`, { method: 'DELETE' })
  },
  deleteHistory(recordId: number) {
    return request<void>(`/api/transfers/history/${recordId}`, { method: 'DELETE' })
  },
  async downloadIncoming(incomingId: number, fileName: string) {
    const token = getToken()
    const res = await fetch(`/api/transfers/incoming/${incomingId}/download`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    })
    if (!res.ok) throw new Error('Download failed')
    const blob = await res.blob()
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = fileName
    a.click()
    URL.revokeObjectURL(url)
  },
}
