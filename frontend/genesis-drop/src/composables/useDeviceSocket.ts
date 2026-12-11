import { onUnmounted, watch } from 'vue'

import { ApiError, api, saveBlob } from '@/api/client'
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

/** The socket authenticates with a short-lived single-use ticket, never the access token. */
function wsUrl(ticket: string) {
  const proto = location.protocol === 'https:' ? 'wss' : 'ws'
  return `${proto}://${location.host}/ws?ticket=${encodeURIComponent(ticket)}`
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
    if (!auth.isAuthenticated || auth.needsDevice) return
    let ticket: string
    try {
      ticket = (await api.wsTicket()).ticket
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) {
        // This device was revoked elsewhere, or the session ended.
        await auth.handleDeviceRevoked()
        return
      }
      scheduleReconnect()
      return
    }
    const ws = new WebSocket(wsUrl(ticket))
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
      session.statusMessage = 'Connection lost. Reconnecting…'
      scheduleReconnect()
    }
  }

  function scheduleReconnect() {
    if (!auth.isAuthenticated || auth.needsDevice || reconnectTimer) return
    reconnectTimer = window.setTimeout(() => {
      reconnectTimer = null
      void connect()
    }, 3000)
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
    saveBlob(blob, pendingMeta.fileName)
    pendingMeta = null
    void session.refreshTransfers()
  }

  watch(
    () => [auth.isAuthenticated, auth.needsDevice] as const,
    ([authed, needsDevice]) => {
      if (authed && !needsDevice) void connect()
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
