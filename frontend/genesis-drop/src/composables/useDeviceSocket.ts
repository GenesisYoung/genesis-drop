import { onUnmounted, watch } from 'vue'

import { getToken } from '@/api/client'
import { useAuthStore } from '@/stores/auth'
import { useSessionStore } from '@/stores/session'
import type { TransferResponse, WsEnvelope } from '@/types/api'

type MetaPayload = {
  transferId?: number
  incomingTransferId?: number
  fileName: string
  fileSize: number
  contentType?: string
  fromDeviceId?: string
  staged?: boolean
}

let socket: WebSocket | null = null
let pendingMeta: MetaPayload | null = null
let reconnectTimer: number | null = null

function wsUrl(token: string, deviceId: string) {
  const proto = location.protocol === 'https:' ? 'wss' : 'ws'
  return `${proto}://${location.host}/ws?token=${encodeURIComponent(token)}&deviceId=${encodeURIComponent(deviceId)}`
}

export function useDeviceSocket() {
  const auth = useAuthStore()
  const session = useSessionStore()

  function disconnect() {
    if (reconnectTimer) {
      window.clearTimeout(reconnectTimer)
      reconnectTimer = null
    }
    if (socket) {
      socket.onclose = null
      socket.close()
      socket = null
    }
    session.socketConnected = false
  }

  async function connect() {
    disconnect()
    const token = getToken()
    if (!auth.isAuthenticated || !token || auth.needsPasskey) return
    let deviceId: string
    try {
      deviceId = await session.ensureDevice()
    } catch {
      return
    }
    const ws = new WebSocket(wsUrl(token, deviceId))
    socket = ws

    ws.binaryType = 'arraybuffer'
    ws.onopen = async () => {
      session.socketConnected = true
      session.statusMessage = 'This device is online'
      await session.refreshDevices()
      await session.refreshTransfers()
    }
    ws.onmessage = (event) => {
      if (typeof event.data === 'string') {
        handleText(JSON.parse(event.data) as WsEnvelope)
        return
      }
      handleBinary(event.data as ArrayBuffer)
    }
    ws.onclose = () => {
      session.socketConnected = false
      session.statusMessage = 'Socket disconnected — retrying…'
      if (auth.isAuthenticated) {
        reconnectTimer = window.setTimeout(() => {
          void connect()
        }, 2000)
      }
    }
  }

  function handleText(message: WsEnvelope) {
    if (message.type === 'DEVICE_PRESENCE') {
      const data = message.data as { deviceId: string; online: boolean }
      session.setDeviceOnline(data.deviceId, data.online)
      return
    }
    if (message.type === 'PENDING_TRANSFERS') {
      session.setPending(message.data as TransferResponse[])
      return
    }
    if (message.type === 'TRANSFER_META') {
      pendingMeta = message.data as MetaPayload
      session.statusMessage = `Receiving ${pendingMeta.fileName}…`
      return
    }
    if (message.type === 'TRANSFER_COMPLETE') {
      session.statusMessage = 'Realtime transfer complete'
      void session.refreshTransfers()
    }
  }

  function handleBinary(buffer: ArrayBuffer) {
    if (!pendingMeta) {
      session.statusMessage = 'Received binary without metadata'
      return
    }
    const blob = new Blob([buffer], {
      type: pendingMeta.contentType || 'application/octet-stream',
    })
    session.addInboundFile({
      fileName: pendingMeta.fileName,
      blob,
      fromDeviceId: pendingMeta.fromDeviceId,
    })
    // Auto-download for convenience
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = pendingMeta.fileName
    a.click()
    URL.revokeObjectURL(url)
    pendingMeta = null
    void session.refreshTransfers()
  }

  watch(
    () => [auth.isAuthenticated, auth.needsPasskey] as const,
    ([authed, needsPasskey]) => {
      if (authed && !needsPasskey) void connect()
      else {
        disconnect()
        if (!authed) session.clearSessionLocal()
      }
    },
    { immediate: true },
  )

  onUnmounted(() => disconnect())

  return { connect, disconnect }
}
