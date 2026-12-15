import { deviceProofMessage, loadDeviceKey, sign, type DeviceKeyRequest } from '@/lib/deviceKey'
import type { AssertionCredentialJSON, RegistrationCredentialJSON } from '@/lib/webauthn'
import type {
  AssertionOptions,
  AuditEventResponse,
  AuthResponse,
  ClaimPairingResponse,
  CreatePairingResponse,
  CredentialResponse,
  DeviceChallengeResponse,
  DeviceResponse,
  DeviceSessionResponse,
  PairingLookupResponse,
  PasskeyBoundResponse,
  RecoveryCodesResponse,
  RecoveryStatusResponse,
  RegistrationOptions,
  SecuritySummary,
  TransferResponse,
  UserResponse,
  WsTicket,
} from '@/types/api'

const TOKEN_KEY = 'gd.token'
/** Written by the pre-device-key client; read once to upgrade that device in place. */
const LEGACY_DEVICE_KEY = 'gd.deviceId'

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY)
}

export function setToken(token: string | null) {
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
}

export function getLegacyDeviceId(): string | null {
  return localStorage.getItem(LEGACY_DEVICE_KEY)
}

export function clearLegacyDeviceId() {
  localStorage.removeItem(LEGACY_DEVICE_KEY)
}

/** Unverified read of the token's claims, only to decide what the UI shows. */
export function tokenClaims(token: string | null): { did?: string; exp?: number } | null {
  if (!token) return null
  const payload = token.split('.')[1]
  if (!payload) return null
  try {
    return JSON.parse(atob(payload.replace(/-/g, '+').replace(/_/g, '/')))
  } catch {
    return null
  }
}

interface RequestOptions extends RequestInit {
  /** Sign a fresh server challenge with this browser's device key. */
  proof?: boolean
}

async function deviceProofHeader(): Promise<string> {
  const key = await loadDeviceKey()
  if (!key?.deviceId) throw new ApiError('This browser is not set up as a device yet', 401)
  const challenge = await request<DeviceChallengeResponse>('/api/devices/challenge', {
    method: 'POST',
    body: JSON.stringify({ deviceId: key.deviceId }),
  })
  const signature = await sign(deviceProofMessage(key.deviceId, challenge.challenge))
  return `${key.deviceId}.${challenge.challenge}.${signature}`
}

async function send(path: string, init: RequestOptions = {}): Promise<Response> {
  const { proof, ...rest } = init
  const headers = new Headers(rest.headers)
  const token = getToken()
  if (token) headers.set('Authorization', `Bearer ${token}`)
  if (rest.body && !(rest.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  if (proof) headers.set('X-Device-Proof', await deviceProofHeader())

  const res = await fetch(path, { ...rest, headers })
  if (!res.ok) {
    let detail = res.statusText || `Request failed (${res.status})`
    try {
      const problem = await res.json()
      detail = problem.detail || problem.message || detail
    } catch {
      /* not JSON */
    }
    if (res.status === 429) detail = 'Too many attempts. Wait a few minutes and try again.'
    throw new ApiError(detail, res.status)
  }
  return res
}

async function request<T>(path: string, init: RequestOptions = {}): Promise<T> {
  const res = await send(path, init)
  if (res.status === 204) return undefined as T
  const text = await res.text()
  return text ? (JSON.parse(text) as T) : (undefined as T)
}

function post<T>(path: string, body?: unknown, init: RequestOptions = {}) {
  return request<T>(path, {
    ...init,
    method: 'POST',
    body: body === undefined ? undefined : JSON.stringify(body),
  })
}

export const api = {
  // --- account -------------------------------------------------------------------
  register(username: string, password: string) {
    return post<AuthResponse>('/api/auth/register', { username, password })
  },
  login(username: string, password: string) {
    return post<AuthResponse>('/api/auth/login', { username, password })
  },
  me() {
    return request<UserResponse>('/api/auth/me')
  },

  // --- passkeys ------------------------------------------------------------------
  registrationOptions() {
    return post<RegistrationOptions>('/api/webauthn/register/options')
  },
  finishRegistration(body: { credential: RegistrationCredentialJSON; label?: string; device?: DeviceKeyRequest }) {
    return post<PasskeyBoundResponse>('/api/webauthn/register', body)
  },
  assertionOptions() {
    return post<AssertionOptions>('/api/webauthn/assert/options')
  },
  finishAssertion(body: { credential: AssertionCredentialJSON; device?: DeviceKeyRequest; legacyDeviceId?: string | null }) {
    return post<PasskeyBoundResponse>('/api/webauthn/assert', body)
  },
  loginOptions(username?: string) {
    return post<AssertionOptions>('/api/webauthn/login/options', username ? { username } : {})
  },
  finishLogin(body: { credential: AssertionCredentialJSON; device?: DeviceKeyRequest; legacyDeviceId?: string | null }) {
    return post<PasskeyBoundResponse>('/api/webauthn/login', body)
  },
  listCredentials() {
    return request<CredentialResponse[]>('/api/webauthn/credentials')
  },
  renameCredential(id: string, label: string) {
    return request<CredentialResponse>(`/api/webauthn/credentials/${encodeURIComponent(id)}`, {
      method: 'PATCH',
      body: JSON.stringify({ label }),
    })
  },
  revokeCredential(id: string) {
    return request<void>(`/api/webauthn/credentials/${encodeURIComponent(id)}`, { method: 'DELETE' })
  },

  // --- devices -------------------------------------------------------------------
  listDevices() {
    return request<DeviceResponse[]>('/api/devices')
  },
  renameDevice(deviceId: string, deviceName: string) {
    return request<DeviceResponse>(`/api/devices/${encodeURIComponent(deviceId)}`, {
      method: 'PATCH',
      body: JSON.stringify({ deviceName }),
    })
  },
  revokeDevice(deviceId: string, revokeCredentials = false) {
    return request<void>(
      `/api/devices/${encodeURIComponent(deviceId)}?revokeCredentials=${revokeCredentials}`,
      { method: 'DELETE' },
    )
  },
  /** Attach this already-bound browser to the session, or renew its token. */
  resumeDevice() {
    return post<DeviceSessionResponse>('/api/devices/resume', undefined, { proof: true })
  },

  // --- pairing -------------------------------------------------------------------
  createPairing(device: DeviceKeyRequest) {
    return post<CreatePairingResponse>('/api/devices/pairing', { device })
  },
  /** 200 approved, 202 pending, 410 denied/expired: all returned, not thrown. */
  async claimPairing(body: { pairingId: string; pollToken: string; signature: string }) {
    try {
      return await post<ClaimPairingResponse>('/api/devices/pairing/claim', body)
    } catch (e) {
      if (e instanceof ApiError && e.status === 410) return { status: 'expired', device: null, auth: null } as ClaimPairingResponse
      throw e
    }
  },
  lookupPairing(code: string) {
    return post<PairingLookupResponse>('/api/devices/pairing/lookup', { code })
  },
  approvePairing(body: { code: string; credential?: AssertionCredentialJSON; password?: string }) {
    return post<{ device: DeviceResponse }>('/api/devices/pairing/approve', body)
  },
  denyPairing(code: string) {
    return post<void>('/api/devices/pairing/deny', { code })
  },

  // --- recovery & security -------------------------------------------------------
  securitySummary() {
    return request<SecuritySummary>('/api/security/summary')
  },
  securityEvents() {
    return request<AuditEventResponse[]>('/api/security/events')
  },
  recoveryStatus() {
    return request<RecoveryStatusResponse>('/api/security/recovery-codes')
  },
  generateRecoveryCodes() {
    return post<RecoveryCodesResponse>('/api/security/recovery-codes')
  },
  redeemRecoveryCode(code: string, device: DeviceKeyRequest) {
    return post<DeviceSessionResponse>('/api/security/recovery-codes/redeem', { code, device })
  },

  // --- transfers -----------------------------------------------------------------
  transfer(toDeviceId: string, file: File) {
    const body = new FormData()
    body.append('toDeviceId', toDeviceId)
    body.append('file', file)
    return request<TransferResponse>('/api/transfers', { method: 'POST', body, proof: true })
  },
  pending() {
    return request<TransferResponse[]>('/api/transfers/pending', { proof: true })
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
  readIncoming(incomingId: number) {
    return readIncomingBlob(incomingId)
  },
  async downloadIncoming(incomingId: number, fileName: string) {
    saveBlob(await readIncomingBlob(incomingId), fileName)
  },
  wsTicket() {
    return post<WsTicket>('/api/ws/ticket', undefined, { proof: true })
  },
}

async function readIncomingBlob(incomingId: number): Promise<Blob> {
  const res = await send(`/api/transfers/incoming/${incomingId}/download`, { proof: true })
  return res.blob()
}

export function saveBlob(blob: Blob, fileName: string) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  a.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
