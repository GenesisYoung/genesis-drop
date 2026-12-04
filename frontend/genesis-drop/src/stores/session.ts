import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { api } from '@/api/client'
import type { DeviceResponse, TransferResponse } from '@/types/api'

const DEVICE_KEY = 'gd.deviceId'

function detectDeviceName() {
  const ua = navigator.userAgent
  if (/iPhone|iPad/.test(ua)) return 'iOS Safari'
  if (/Android/.test(ua)) return 'Android Browser'
  if (/Mac/.test(ua)) return 'Mac Browser'
  if (/Windows/.test(ua)) return 'Windows Browser'
  return 'Web Browser'
}

function detectDeviceType() {
  if (/Mobi|Android/i.test(navigator.userAgent)) return 2
  return 1
}

export const useSessionStore = defineStore('session', () => {
  const devices = ref<DeviceResponse[]>([])
  const currentDeviceId = ref<string | null>(localStorage.getItem(DEVICE_KEY))
  const pending = ref<TransferResponse[]>([])
  const history = ref<TransferResponse[]>([])
  const inboundFiles = ref<{ fileName: string; blob: Blob; fromDeviceId?: string }[]>([])
  const socketConnected = ref(false)
  const statusMessage = ref<string | null>(null)

  const currentDevice = computed(() => devices.value.find((d) => d.id === currentDeviceId.value) ?? null)
  const otherDevices = computed(() => devices.value.filter((d) => d.id !== currentDeviceId.value))

  async function ensureDevice() {
    devices.value = await api.listDevices()
    if (currentDeviceId.value && devices.value.some((d) => d.id === currentDeviceId.value)) {
      return currentDeviceId.value
    }
    const created = await api.registerDevice(detectDeviceName(), detectDeviceType())
    currentDeviceId.value = created.id
    localStorage.setItem(DEVICE_KEY, created.id)
    devices.value = await api.listDevices()
    return created.id
  }

  async function refreshDevices() {
    devices.value = await api.listDevices()
  }

  async function refreshTransfers() {
    if (!currentDeviceId.value) return
    pending.value = await api.pending(currentDeviceId.value)
    history.value = await api.history()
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
    setDeviceOnline,
    setPending,
    addInboundFile,
    clearSessionLocal,
  }
})
