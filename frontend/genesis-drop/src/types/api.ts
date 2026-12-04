export interface UserResponse {
  id: number
  username: string
}

export interface AuthResponse {
  accessToken: string
  tokenType: string
  expiresAt: string
  user: UserResponse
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
