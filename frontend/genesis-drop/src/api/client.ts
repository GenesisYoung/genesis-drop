import type { AuthResponse, DeviceResponse, TransferResponse, UserResponse } from '@/types/api'

const TOKEN_KEY = 'gd.token'

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY)
}

export function setToken(token: string | null) {
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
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
  registerDevice(deviceName: string, deviceType = 1) {
    return request<DeviceResponse>('/api/devices', {
      method: 'POST',
      body: JSON.stringify({ deviceName, deviceType }),
    })
  },
  deleteDevice(deviceId: string) {
    return request<void>(`/api/devices/${deviceId}`, { method: 'DELETE' })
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
