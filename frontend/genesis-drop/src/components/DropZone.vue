<script setup lang="ts">
import { computed, ref, watch } from 'vue'

import { api } from '@/api/client'
import { errorMessage, formatBytes } from '@/lib/format'
import { useSessionStore } from '@/stores/session'

/** Pick (or drop) a file and a target device, then send it. */
const session = useSessionStore()
const emit = defineEmits<{ error: [message: string] }>()

const MAX_BYTES = 512 * 1024 * 1024

const targetDeviceId = ref('')
const file = ref<File | null>(null)
const input = ref<HTMLInputElement | null>(null)
const sending = ref(false)
const dragging = ref(false)

const tooLarge = computed(() => !!file.value && file.value.size > MAX_BYTES)
const canSend = computed(() => !!targetDeviceId.value && !!file.value && !tooLarge.value && !sending.value)

watch(
  () => session.otherDevices,
  (devices) => {
    if (!devices.some((d) => d.id === targetDeviceId.value)) targetDeviceId.value = devices[0]?.id ?? ''
  },
  { immediate: true },
)

function pick(event: Event) {
  file.value = (event.target as HTMLInputElement).files?.[0] ?? null
}

function drop(event: DragEvent) {
  dragging.value = false
  const dropped = event.dataTransfer?.files?.[0]
  if (dropped) file.value = dropped
}

function clear() {
  file.value = null
  if (input.value) input.value.value = ''
}

async function send() {
  if (!canSend.value || !file.value) return
  sending.value = true
  try {
    const result = await api.transfer(targetDeviceId.value, file.value)
    session.statusMessage =
      result.deliveryMode === 'realtime'
        ? `Sent ${result.fileName} in real time`
        : `Stored ${result.fileName} until the other device comes online`
    clear()
    await session.refreshTransfers()
  } catch (e) {
    emit('error', errorMessage(e, 'Transfer failed'))
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <article class="panel card-section">
    <h2>Send a file</h2>
    <p class="muted">
      From <strong>{{ session.currentDevice?.deviceName || 'this browser' }}</strong>
    </p>
    <div class="field">
      <label for="target">To device</label>
      <select id="target" v-model="targetDeviceId" :disabled="!session.otherDevices.length">
        <option v-if="!session.otherDevices.length" value="">No other devices yet</option>
        <option v-for="device in session.otherDevices" :key="device.id" :value="device.id">
          {{ device.deviceName }} — {{ device.online ? 'online' : 'offline' }}
        </option>
      </select>
    </div>
    <div
      class="zone"
      :class="{ dragging }"
      @dragover.prevent="dragging = true"
      @dragleave="dragging = false"
      @drop.prevent="drop"
    >
      <input id="file" ref="input" class="file-native" type="file" @change="pick" />
      <label for="file" class="file-trigger">Choose file</label>
      <div class="file-meta">
        <template v-if="file">
          <strong>{{ file.name }}</strong>
          <span class="muted">{{ formatBytes(file.size) }}</span>
          <button class="linkish" type="button" @click="clear">Clear</button>
        </template>
        <span v-else class="muted">or drop it here</span>
      </div>
    </div>
    <p v-if="tooLarge" class="banner bad">Files can be at most 512 MB.</p>
    <button class="btn" type="button" :disabled="!canSend" @click="send">
      {{ sending ? 'Sending…' : 'Send' }}
    </button>
    <p class="muted hint">
      If the other device is online it receives the file right away; otherwise the file waits on the
      server for up to 24 hours.
    </p>
  </article>
</template>

<style scoped>
.zone {
  display: grid;
  grid-template-columns: auto 1fr;
  gap: 0.75rem;
  align-items: center;
  border: 1px dashed var(--line);
  background: rgba(255, 255, 255, 0.7);
  border-radius: 12px;
  padding: 0.9rem;
  transition: border-color 160ms ease, background 160ms ease;
}

.zone.dragging {
  border-color: var(--moss);
  background: rgba(47, 154, 114, 0.08);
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
  padding: 0.55rem 1rem;
  border-radius: 999px;
  background: var(--ink);
  color: var(--paper);
  font-weight: 600;
  cursor: pointer;
}

.file-trigger:hover {
  background: var(--moss);
}

.file-native:focus-visible + .file-trigger {
  outline: 2px solid var(--moss);
  outline-offset: 2px;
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

.hint {
  font-size: 0.9rem;
}
</style>
