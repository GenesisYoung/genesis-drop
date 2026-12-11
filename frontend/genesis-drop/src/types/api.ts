import type { CreationOptionsJSON, RequestOptionsJSON } from '@/lib/webauthn'

export interface UserResponse {
  id: number
  username: string
  hasPasskey: boolean
}

export interface AuthResponse {
  accessToken: string
  tokenType: string
  expiresAt: string
  user: UserResponse
  passkeyRequired: boolean
  deviceRequired: boolean
  /** Set when the token is bound to this browser's device. */
  deviceId: string | null
}

export type BoundVia = 'passkey' | 'approval' | 'recovery' | 'legacy'

export interface DeviceResponse {
  id: string
  deviceName: string
  deviceType: number
  online: boolean
  homePath: string | null
  lastSeenAt: string | null
  createdAt: string | null
  boundVia: BoundVia
  hasKey: boolean
}

export type SyncState = 'synced' | 'syncable' | 'device-bound' | 'unknown'

export interface CredentialResponse {
  id: string
  label: string | null
  createdAt: string
  lastUsedAt: string | null
  backupEligible: boolean | null
  backupState: boolean | null
  syncState: SyncState
  userVerified: boolean | null
  transports: string[]
  deviceId: string | null
  deviceName: string | null
}

export interface TransferResponse {
  id: number
  fileName: string
  fileSize: number
  sourceDeviceId: string
  targetDeviceId: string
  status: string
  deliveryMode: string
  incomingTransferId: number | null
  startTime: string
  endTime: string | null
  expiresAt: string | null
}

export interface WsEnvelope {
  type: string
  toDeviceId?: string | null
  data?: unknown
}

export interface RegistrationOptions {
  challenge: string
  publicKey: CreationOptionsJSON
}

export interface AssertionOptions {
  challenge: string
  publicKey: RequestOptionsJSON
}

export interface PasskeyBoundResponse {
  device: DeviceResponse | null
  auth: AuthResponse
  credential: CredentialResponse | null
}

export interface DeviceSessionResponse {
  device: DeviceResponse
  auth: AuthResponse
}

export interface DeviceChallengeResponse {
  deviceId: string
  challenge: string
  expiresAt: string
}

export interface CreatePairingResponse {
  pairingId: string
  code: string
  pollToken: string
  expiresAt: string
  approveUrl: string
}

export interface ClaimPairingResponse {
  status: 'pending' | 'approved' | 'denied' | 'expired' | 'claimed'
  device: DeviceResponse | null
  auth: AuthResponse | null
}

export interface PairingLookupResponse {
  pairingId: string
  deviceName: string
  deviceType: number
  userAgent: string | null
  ipAddress: string | null
  createdAt: string
  expiresAt: string
  approvalMethod: 'passkey' | 'password'
  assertion: AssertionOptions | null
}

export interface RecoveryStatusResponse {
  remaining: number
  total: number
  generatedAt: string | null
}

export interface RecoveryCodesResponse {
  codes: string[]
  generatedAt: string
}

export interface SecuritySummary {
  allowPasswordEnrollment: boolean
  recoveryCodesRemaining: number
}

export interface AuditEventResponse {
  type: string
  detail: string | null
  deviceId: string | null
  ipAddress: string | null
  userAgent: string | null
  createdAt: string
}

export interface WsTicket {
  ticket: string
  expiresAt: string
}
