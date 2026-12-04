<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'

import { api } from '@/api/client'
import { useDeviceSocket } from '@/composables/useDeviceSocket'
import { useAuthStore } from '@/stores/auth'
import { useSessionStore } from '@/stores/session'

const auth = useAuthStore()
const session = useSessionStore()
const router = useRouter()
useDeviceSocket()

const targetDeviceId = ref('')
const selectedFile = ref<File | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const sending = ref(false)
const error = ref<string | null>(null)

const canSend = computed(
  () => !!session.currentDeviceId && !!targetDeviceId.value && !!selectedFile.value && !sending.value,
)

onMounted(async () => {
  try {
    await session.ensureDevice()
    await session.refreshTransfers()
    const firstOther = session.otherDevices[0]
    if (!targetDeviceId.value && firstOther) {
      targetDeviceId.value = firstOther.id
    }
  } catch (e) {
    auth.passkeyRequired = true
    await router.replace({ name: 'setup-passkey' })
  }
})

function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  selectedFile.value = input.files?.[0] ?? null
}

function clearFile() {
  selectedFile.value = null
  if (fileInput.value) fileInput.value.value = ''
}

async function sendFile() {
  if (!canSend.value || !session.currentDeviceId || !selectedFile.value) return
  sending.value = true
  error.value = null
  try {
    const result = await api.transfer(session.currentDeviceId, targetDeviceId.value, selectedFile.value)
    session.statusMessage =
      result.deliveryMode === 'realtime'
        ? `Sent ${result.fileName} in real time`
        : `Staged ${result.fileName} for 24h (receiver offline)`
    clearFile()
    await session.refreshTransfers()
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Transfer failed'
  } finally {
    sending.value = false
  }
}

async function downloadPending(id: number, fileName: string) {
  try {
    await api.downloadIncoming(id, fileName)
    await session.refreshTransfers()
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Download failed'
  }
}

async function deleteDevice(deviceId: string) {
  if (!confirm('Delete this device and its passkey?')) return
  try {
    await session.removeDevice(deviceId)
    if (!session.currentDeviceId) {
      auth.passkeyRequired = true
      await router.replace({ name: 'setup-passkey' })
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Could not delete device'
  }
}

async function deleteIncoming(id: number) {
  try {
    await session.removeIncoming(id)
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Could not delete file'
  }
}

async function deleteHistory(id: number) {
  try {
    await session.removeHistory(id)
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Could not delete record'
  }
}

function saveInbound(fileName: string, blob: Blob) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  a.click()
  URL.revokeObjectURL(url)
}

function logout() {
  auth.logout()
  session.clearSessionLocal()
  void router.push({ name: 'login' })
}

function formatBytes(size: number) {
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / (1024 * 1024)).toFixed(1)} MB`
}
</script>

<template>
  <div class="shell home">
    <header class="topbar">
      <div>
        <p class="eyebrow">Signed in as {{ auth.user?.username }}</p>
        <h1 class="brand">Genesis Drop</h1>
      </div>
      <div class="top-actions">
        <span class="presence" :class="{ live: session.socketConnected }">
          <span class="dot" :class="session.socketConnected ? 'on' : 'off'"></span>
          {{ session.socketConnected ? 'Online' : 'Connecting…' }}
        </span>
        <button class="btn secondary" type="button" @click="logout">Log out</button>
      </div>
    </header>

    <p v-if="session.statusMessage" class="status">{{ session.statusMessage }}</p>
    <p v-if="error" class="error">{{ error }}</p>

    <section class="grid">
      <article class="panel send">
        <h2>Send a file</h2>
        <p class="muted">
          This device: <strong>{{ session.currentDevice?.deviceName || '…' }}</strong>
        </p>
        <div class="field">
          <label for="target">To device</label>
          <select id="target" v-model="targetDeviceId">
            <option disabled value="">Select a device</option>
            <option v-for="device in session.otherDevices" :key="device.id" :value="device.id">
              {{ device.deviceName }} — {{ device.online ? 'online' : 'offline' }}
            </option>
          </select>
        </div>
        <div class="field">
          <span class="label">File</span>
          <div class="file-picker">
            <input
              id="file"
              ref="fileInput"
              class="file-native"
              type="file"
              @change="onFileChange"
            />
            <label for="file" class="file-trigger">Choose file</label>
            <div class="file-meta">
              <template v-if="selectedFile">
                <strong>{{ selectedFile.name }}</strong>
                <span class="muted">{{ formatBytes(selectedFile.size) }}</span>
                <button class="linkish" type="button" @click="clearFile">Clear</button>
              </template>
              <span v-else class="muted">No file selected</span>
            </div>
          </div>
        </div>
        <button class="btn" type="button" :disabled="!canSend" @click="sendFile">
          {{ sending ? 'Sending…' : 'Send' }}
        </button>
        <p class="hint muted">
          Online target → realtime socket delivery. Offline target → stored on the server for 24 hours.
        </p>
      </article>

      <article class="panel devices">
        <div class="section-head">
          <h2>Your devices</h2>
          <button class="btn secondary" type="button" @click="session.refreshDevices()">Refresh</button>
        </div>
        <ul>
          <li v-for="device in session.devices" :key="device.id">
            <div>
              <strong>{{ device.deviceName }}</strong>
              <span v-if="device.id === session.currentDeviceId" class="you">this device</span>
              <p class="muted">{{ device.id.slice(0, 8) }}…</p>
            </div>
            <div class="row-actions">
              <span class="presence">
                <span class="dot" :class="device.online ? 'on' : 'off'"></span>
                {{ device.online ? 'Online' : 'Offline' }}
              </span>
              <button class="btn danger" type="button" @click="deleteDevice(device.id)">Delete</button>
            </div>
          </li>
        </ul>
        <p v-if="!session.otherDevices.length" class="muted empty">
          Add another device by signing in there and creating a passkey for it.
        </p>
      </article>
    </section>

    <section class="panel inbox">
      <div class="section-head">
        <h2>Incoming</h2>
        <button class="btn secondary" type="button" @click="session.refreshTransfers()">Refresh</button>
      </div>

      <div class="split">
        <div>
          <h3>Staged on server</h3>
          <ul v-if="session.pending.length">
            <li v-for="item in session.pending" :key="item.id">
              <div>
                <strong>{{ item.fileName }}</strong>
                <p class="muted">
                  {{ formatBytes(item.fileSize) }}
                  <template v-if="item.expiresAt">
                    · expires {{ new Date(item.expiresAt).toLocaleString() }}
                  </template>
                </p>
              </div>
              <div class="row-actions">
                <button
                  class="btn secondary"
                  type="button"
                  @click="downloadPending(item.incomingTransferId || item.id, item.fileName)"
                >
                  Download
                </button>
                <button
                  class="btn danger"
                  type="button"
                  @click="deleteIncoming(item.incomingTransferId || item.id)"
                >
                  Delete
                </button>
              </div>
            </li>
          </ul>
          <p v-else class="muted">No staged files waiting.</p>
        </div>

        <div>
          <h3>Received live</h3>
          <ul v-if="session.inboundFiles.length">
            <li v-for="(file, index) in session.inboundFiles" :key="`${file.fileName}-${index}`">
              <div>
                <strong>{{ file.fileName }}</strong>
                <p class="muted">{{ formatBytes(file.blob.size) }}</p>
              </div>
              <div class="row-actions">
                <button class="btn secondary" type="button" @click="saveInbound(file.fileName, file.blob)">
                  Save again
                </button>
                <button class="btn danger" type="button" @click="session.removeInboundLocal(index)">
                  Delete
                </button>
              </div>
            </li>
          </ul>
          <p v-else class="muted">Realtime arrivals show up here.</p>
        </div>
      </div>
    </section>

    <section class="panel history">
      <h2>Recent transfers</h2>
      <ul v-if="session.history.length">
        <li v-for="item in session.history.slice(0, 12)" :key="`${item.id}-${item.startTime}`">
          <div>
            <strong>{{ item.fileName }}</strong>
            <p class="muted">
              {{ item.deliveryMode }} · {{ item.status }} · {{ formatBytes(item.fileSize) }}
            </p>
          </div>
          <button class="btn danger" type="button" @click="deleteHistory(item.id)">Delete</button>
        </li>
      </ul>
      <p v-else class="muted">No transfers yet.</p>
    </section>
  </div>
</template>

<style scoped>
.home {
  animation: rise-in 420ms ease both;
  display: grid;
  gap: 1.1rem;
}

.topbar {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  align-items: end;
  flex-wrap: wrap;
}

.eyebrow {
  text-transform: uppercase;
  letter-spacing: 0.14em;
  font-size: 0.72rem;
  font-weight: 700;
  color: var(--ember);
}

.brand {
  font-size: clamp(2rem, 4vw, 3rem);
  line-height: 1;
}

.top-actions {
  display: flex;
  gap: 0.7rem;
  align-items: center;
}

.presence {
  display: inline-flex;
  gap: 0.45rem;
  align-items: center;
  font-weight: 600;
}

.presence.live {
  color: var(--moss);
}

.status,
.error {
  padding: 0.7rem 1rem;
  border-radius: 12px;
}

.status {
  background: rgba(47, 154, 114, 0.12);
}

.error {
  background: rgba(155, 44, 44, 0.1);
  color: #9b2c2c;
}

.grid {
  display: grid;
  gap: 1rem;
}

@media (min-width: 900px) {
  .grid {
    grid-template-columns: 1.1fr 0.9fr;
  }
}

.panel {
  padding: 1.25rem;
}

.panel h2 {
  font-family: var(--font-display);
  font-size: 1.45rem;
  margin-bottom: 0.75rem;
}

.panel h3 {
  font-size: 0.95rem;
  margin-bottom: 0.6rem;
}

.send,
.devices,
.inbox,
.history {
  display: grid;
  gap: 0.85rem;
}

.section-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 0.75rem;
}

.section-head h2 {
  margin-bottom: 0;
}

.label {
  font-size: 0.85rem;
  font-weight: 600;
  color: var(--ink-soft);
}

.file-picker {
  display: grid;
  grid-template-columns: auto 1fr;
  gap: 0.75rem;
  align-items: center;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.7);
  border-radius: 12px;
  padding: 0.55rem 0.7rem;
}

.file-native {
  position: absolute;
  width: 1px;
  height: 1px;
  opacity: 0;
  overflow: hidden;
  clip: rect(0 0 0 0);
}

.file-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 0.55rem 1rem;
  border-radius: 999px;
  background: var(--ink);
  color: var(--paper);
  font-weight: 600;
  cursor: pointer;
  transition:
    transform 160ms ease,
    background 160ms ease;
}

.file-trigger:hover {
  transform: translateY(-1px);
  background: var(--moss);
}

.file-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem 0.7rem;
  align-items: baseline;
  min-width: 0;
}

.file-meta strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}

.linkish {
  border: 0;
  background: transparent;
  color: var(--ember);
  font-weight: 600;
  cursor: pointer;
  padding: 0;
}

.btn.danger {
  background: transparent;
  color: #8f2f2f;
  border: 1px solid rgba(143, 47, 47, 0.28);
  padding: 0.45rem 0.8rem;
}

.btn.danger:hover {
  background: rgba(143, 47, 47, 0.08);
  color: #8f2f2f;
}

.row-actions {
  display: flex;
  gap: 0.5rem;
  align-items: center;
  flex-wrap: wrap;
  justify-content: flex-end;
}

ul {
  list-style: none;
  display: grid;
  gap: 0.65rem;
}

li {
  display: flex;
  justify-content: space-between;
  gap: 0.8rem;
  align-items: center;
  padding: 0.75rem 0;
  border-top: 1px solid var(--line);
}

li:first-child {
  border-top: 0;
  padding-top: 0;
}

.you {
  margin-left: 0.45rem;
  font-size: 0.75rem;
  font-weight: 700;
  color: var(--ember);
  text-transform: uppercase;
  letter-spacing: 0.08em;
}

.hint {
  font-size: 0.9rem;
}

.empty {
  padding-top: 0.4rem;
}

.split {
  display: grid;
  gap: 1.25rem;
}

@media (min-width: 800px) {
  .split {
    grid-template-columns: 1fr 1fr;
  }
}
</style>
