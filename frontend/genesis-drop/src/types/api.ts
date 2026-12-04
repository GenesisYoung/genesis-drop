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
  deviceId: string | null
}

export interface DeviceResponse {
  id: string
  deviceName: string
  deviceType: number
  online: boolean
  homePath: string | null
  lastSeenAt: string | null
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

export interface PasskeyBoundResponse {
  device: DeviceResponse
  auth: AuthResponse
}
