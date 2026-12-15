import { onUnmounted, watch } from 'vue'

import { ApiError, api, saveBlob } from '@/api/client'
import { createLiveReceiveQueue, type LiveMeta } from '@/lib/liveReceive'
import { useAuthStore } from '@/stores/auth'
import { useSessionStore } from '@/stores/session'
import type { TransferResponse, WsEnvelope } from '@/types/api'

let socket: WebSocket | null = null
/** More than one live file can be in flight; a single slot would rename the next file. */
const incoming = createLiveReceiveQueue()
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
    incoming.clear()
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
      incoming.clear()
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
      const meta = message.data as LiveMeta
      if (!meta?.fileName) return
      incoming.push(meta)
      session.statusMessage = `Receiving ${meta.fileName}…`
      return
    }
    if (message.type === 'TRANSFER_ABORT') {
      const data = message.data as { transferId?: number; fileName?: string }
      if (data?.transferId == null) incoming.dropHead()
      else incoming.drop(data.transferId)
      session.statusMessage = data?.fileName
        ? `Live delivery of ${data.fileName} was interrupted`
        : 'Live delivery was interrupted'
      return
    }
    if (message.type === 'TRANSFER_COMPLETE') {
      const data = message.data as { transferId?: number }
      // The binary frame is sent first. Dropping here only removes a name whose bytes never arrived.
      incoming.drop(data?.transferId)
      session.statusMessage = 'Realtime transfer complete'
      void session.refreshTransfers()
    }
  }

  function handleBinary(buffer: ArrayBuffer) {
    const meta = incoming.take(buffer.byteLength)
    if (!meta) {
      session.statusMessage = 'Received binary without metadata'
      return
    }
    const blob = new Blob([buffer], {
      type: meta.contentType || 'application/octet-stream',
    })
    session.addInboundFile({
      fileName: meta.fileName,
      blob,
      fromDeviceId: meta.fromDeviceId,
      transferId: meta.transferId,
    })
    // Auto-download for convenience. Save all remains if the browser blocks a later file.
    saveBlob(blob, meta.fileName)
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
