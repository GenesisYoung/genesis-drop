import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { api } from '@/api/client'
import { useAuthStore } from '@/stores/auth'
import type { DeviceResponse, TransferResponse } from '@/types/api'

export interface InboundFile {
  fileName: string
  blob: Blob
  fromDeviceId?: string
  transferId?: number
}

/** Devices and transfers of the signed-in user, from this device's point of view. */
export const useSessionStore = defineStore('session', () => {
  const auth = useAuthStore()

  const devices = ref<DeviceResponse[]>([])
  const pending = ref<TransferResponse[]>([])
  const history = ref<TransferResponse[]>([])
  const inboundFiles = ref<InboundFile[]>([])
  const socketConnected = ref(false)
  const statusMessage = ref<string | null>(null)
  const loadingDevices = ref(false)
  const loadingTransfers = ref(false)

  const currentDeviceId = computed(() => auth.deviceId)
  const currentDevice = computed(() => devices.value.find((d) => d.id === currentDeviceId.value) ?? null)
  const otherDevices = computed(() => devices.value.filter((d) => d.id !== currentDeviceId.value))

  async function refreshDevices() {
    loadingDevices.value = true
    try {
      devices.value = await api.listDevices()
    } finally {
      loadingDevices.value = false
    }
  }

  async function refreshTransfers() {
    if (!currentDeviceId.value) return
    loadingTransfers.value = true
    try {
      const [p, h] = await Promise.all([api.pending(), api.history()])
      pending.value = p
      history.value = h
    } finally {
      loadingTransfers.value = false
    }
  }

  async function renameDevice(deviceId: string, name: string) {
    const updated = await api.renameDevice(deviceId, name)
    devices.value = devices.value.map((d) => (d.id === deviceId ? updated : d))
  }

  async function removeDevice(deviceId: string, revokeCredentials = false) {
    await api.revokeDevice(deviceId, revokeCredentials)
    if (deviceId === currentDeviceId.value) {
      // Removing this browser also ends its session (the token names the device).
      await auth.handleDeviceRevoked()
      return
    }
    await refreshDevices()
  }

  async function removeIncoming(incomingId: number) {
    await api.deleteIncoming(incomingId)
    await refreshTransfers()
  }

  async function removeHistory(recordId: number) {
    await api.deleteHistory(recordId)
    await refreshTransfers()
  }

  function removeInboundLocal(index: number) {
    inboundFiles.value = inboundFiles.value.filter((_, i) => i !== index)
  }

  function setDeviceOnline(deviceId: string, online: boolean) {
    devices.value = devices.value.map((d) => (d.id === deviceId ? { ...d, online } : d))
  }

  function setPending(list: TransferResponse[]) {
    pending.value = list
  }

  function addInboundFile(file: InboundFile) {
    inboundFiles.value = [file, ...inboundFiles.value]
  }

  function clearSessionLocal() {
    devices.value = []
    pending.value = []
    history.value = []
    inboundFiles.value = []
    socketConnected.value = false
    statusMessage.value = null
  }

  return {
    devices,
    pending,
    history,
    inboundFiles,
    socketConnected,
    statusMessage,
    loadingDevices,
    loadingTransfers,
    currentDeviceId,
    currentDevice,
    otherDevices,
    refreshDevices,
    refreshTransfers,
    renameDevice,
    removeDevice,
    removeIncoming,
    removeHistory,
    removeInboundLocal,
    setDeviceOnline,
    setPending,
    addInboundFile,
    clearSessionLocal,
  }
})
