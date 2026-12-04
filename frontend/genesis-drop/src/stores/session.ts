import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { api, getStoredDeviceId, setStoredDeviceId } from '@/api/client'
import type { DeviceResponse, TransferResponse } from '@/types/api'

export const useSessionStore = defineStore('session', () => {
  const devices = ref<DeviceResponse[]>([])
  const currentDeviceId = ref<string | null>(getStoredDeviceId())
  const pending = ref<TransferResponse[]>([])
  const history = ref<TransferResponse[]>([])
  const inboundFiles = ref<{ fileName: string; blob: Blob; fromDeviceId?: string }[]>([])
  const socketConnected = ref(false)
  const statusMessage = ref<string | null>(null)

  const currentDevice = computed(() => devices.value.find((d) => d.id === currentDeviceId.value) ?? null)
  const otherDevices = computed(() => devices.value.filter((d) => d.id !== currentDeviceId.value))

  async function ensureDevice() {
    devices.value = await api.listDevices()
    const stored = getStoredDeviceId()
    if (stored && devices.value.some((d) => d.id === stored)) {
      currentDeviceId.value = stored
      return stored
    }
    currentDeviceId.value = null
    setStoredDeviceId(null)
    throw new Error('This browser is not bound to a passkey device yet')
  }

  async function refreshDevices() {
    devices.value = await api.listDevices()
  }

  async function refreshTransfers() {
    if (!currentDeviceId.value) return
    pending.value = await api.pending(currentDeviceId.value)
    history.value = await api.history()
  }

  async function removeDevice(deviceId: string) {
    await api.deleteDevice(deviceId)
    if (currentDeviceId.value === deviceId) {
      currentDeviceId.value = null
      setStoredDeviceId(null)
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

  function addInboundFile(file: { fileName: string; blob: Blob; fromDeviceId?: string }) {
    inboundFiles.value = [file, ...inboundFiles.value]
  }

  function clearSessionLocal() {
    devices.value = []
    pending.value = []
    history.value = []
    inboundFiles.value = []
    socketConnected.value = false
    currentDeviceId.value = getStoredDeviceId()
  }

  return {
    devices,
    currentDeviceId,
    pending,
    history,
    inboundFiles,
    socketConnected,
    statusMessage,
    currentDevice,
    otherDevices,
    ensureDevice,
    refreshDevices,
    refreshTransfers,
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
