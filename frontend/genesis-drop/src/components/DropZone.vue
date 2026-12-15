<script setup lang="ts">
import { computed, ref, watch } from 'vue'

import { api } from '@/api/client'
import {
  MAX_BATCH_FILES,
  MAX_FILE_BYTES,
  appendFiles,
  describeSendResult,
  filesFromDrop,
  filesFromList,
  pendingSend,
  removeFile,
  selectionError,
  sendQueued,
  totalBytes,
  type DroppedItem,
  type QueuedFile,
} from '@/lib/batchTransfer'
import { errorMessage, formatBytes } from '@/lib/format'
import { useSessionStore } from '@/stores/session'

/** Pick or drop one or more files and send them to one of this user's devices. */
const session = useSessionStore()
const emit = defineEmits<{ error: [message: string] }>()

const targetDeviceId = ref('')
const files = ref<QueuedFile[]>([])
const input = ref<HTMLInputElement | null>(null)
const sending = ref(false)
const dragging = ref(false)
const notice = ref<string | null>(null)

const total = computed(() => totalBytes(files.value))
const problem = computed(() => selectionError(files.value))
const failedCount = computed(() => files.value.filter((file) => file.status === 'failed').length)
const unsent = computed(() => pendingSend(files.value, 'all-unsent'))
const canSend = computed(
  () => !!targetDeviceId.value && unsent.value.length > 0 && !problem.value && !sending.value,
)
const sendLabel = computed(() => {
  if (sending.value) return 'Sending…'
  if (failedCount.value > 0 && unsent.value.every((file) => file.status === 'failed') && unsent.value.length > 1) {
    return 'Retry failed'
  }
  if (unsent.value.length > 1) return `Send ${unsent.value.length} files`
  return 'Send'
})

watch(
  () => session.otherDevices,
  (devices) => {
    if (!devices.some((device) => device.id === targetDeviceId.value)) {
      targetDeviceId.value = devices[0]?.id ?? ''
    }
  },
  { immediate: true },
)

function addIncoming(incoming: File[], folderCount: number) {
  notice.value =
    folderCount > 0 ? 'Folders are not uploaded. Drop the files themselves.' : null
  if (incoming.length === 0) return
  files.value = appendFiles(files.value, incoming)
}

function pick(event: Event) {
  const picker = event.target as HTMLInputElement
  addIncoming(filesFromList(picker.files), 0)
  picker.value = ''
}

function drop(event: DragEvent) {
  dragging.value = false
  const transfer = event.dataTransfer
  const itemList = transfer?.items
  if (!itemList || itemList.length === 0) {
    addIncoming(filesFromList(transfer?.files), 0)
    return
  }
  const items: DroppedItem[] = []
  for (const raw of Array.from(itemList)) {
    const entry = (
      raw as DataTransferItem & { webkitGetAsEntry?: () => { isDirectory: boolean } | null }
    ).webkitGetAsEntry?.()
    if (entry?.isDirectory) {
      items.push({ isDirectory: true, file: null })
      continue
    }
    items.push({ isDirectory: false, file: raw.getAsFile() })
  }
  const dropped = filesFromDrop(items, Array.from(transfer?.files ?? []))
  addIncoming(dropped.files, dropped.folderCount)
}

function remove(id: string) {
  files.value = removeFile(files.value, id)
}

function clearSelection() {
  files.value = []
  notice.value = null
  if (input.value) input.value.value = ''
}

function tooBig(item: QueuedFile) {
  return item.size > MAX_FILE_BYTES
}

function rowDetail(item: QueuedFile): string {
  if (tooBig(item)) return 'Larger than 512 MB'
  if (item.status === 'sending') return 'Sending…'
  if (item.status === 'sent') return item.deliveryMode === 'realtime' ? 'Sent' : 'Stored on the server'
  if (item.status === 'failed') return item.error || 'Failed'
  return ''
}

async function send(mode: 'all-unsent' | 'failed-only' = 'all-unsent') {
  const batch = pendingSend(files.value, mode)
  if (!targetDeviceId.value || batch.length === 0 || problem.value || sending.value) return
  const target = targetDeviceId.value
  emit('error', '')
  sending.value = true
  try {
    const outcomes = await sendQueued(
      batch,
      (file) => api.transfer(target, file),
      (id, patch) => {
        const item = files.value.find((candidate) => candidate.id === id)
        if (!item) return
        if (patch.status) item.status = patch.status
        item.error = patch.error
        if (patch.deliveryMode) item.deliveryMode = patch.deliveryMode
        if (patch.status === 'sending' && batch.length > 1) {
          const index = batch.findIndex((candidate) => candidate.id === id) + 1
          session.statusMessage = `Sending ${item.name} (${index} of ${batch.length})…`
        }
      },
    )
    const failed = outcomes.filter((outcome) => !outcome.ok)
    if (failed.length === 0 && outcomes.length > 0) {
      session.statusMessage = describeSendResult(outcomes)
    } else if (failed.length > 0) {
      session.statusMessage = null
      const only = outcomes.length === 1 ? failed[0] : undefined
      emit('error', (only ? only.error : describeSendResult(outcomes)) || 'Transfer failed')
    }
    const sentIds = new Set(outcomes.filter((outcome) => outcome.ok).map((outcome) => outcome.id))
    if (outcomes.length > 0 && outcomes.every((outcome) => outcome.ok)) clearSelection()
    else files.value = files.value.filter((item) => !sentIds.has(item.id))
    if (outcomes.some((outcome) => outcome.ok)) await session.refreshTransfers()
  } catch (error) {
    emit('error', errorMessage(error, 'Transfer failed'))
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <article class="panel card-section">
    <h2>Send files</h2>
    <p class="muted">
      From <strong>{{ session.currentDevice?.deviceName || 'this browser' }}</strong>
    </p>
    <div class="field">
      <label for="target">To device</label>
      <select id="target" v-model="targetDeviceId" :disabled="!session.otherDevices.length || sending">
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
      <input id="file" ref="input" class="file-native" type="file" multiple @change="pick" />
      <label for="file" class="file-trigger">Choose files</label>
      <div class="file-meta">
        <template v-if="files.length">
          <strong>{{ files.length }} {{ files.length === 1 ? 'file' : 'files' }}</strong>
          <span class="muted">{{ formatBytes(total) }} total</span>
          <button class="linkish" type="button" :disabled="sending" @click="clearSelection">Clear</button>
        </template>
        <span v-else class="muted">or drop them here</span>
      </div>
    </div>

    <ul v-if="files.length" class="item-list file-list">
      <li v-for="item in files" :key="item.id" :class="{ failed: item.status === 'failed' || tooBig(item) }">
        <div class="file-copy">
          <strong>{{ item.name }}</strong>
          <p class="muted">
            {{ formatBytes(item.size) }}
            <template v-if="rowDetail(item)"> · {{ rowDetail(item) }}</template>
          </p>
        </div>
        <button class="linkish" type="button" :disabled="sending" @click="remove(item.id)">Remove</button>
      </li>
    </ul>
    <p v-if="files.length" class="total">
      <span>Total</span>
      <span>{{ formatBytes(total) }}</span>
    </p>

    <p v-if="notice" class="banner bad">{{ notice }}</p>
    <p v-if="problem" class="banner bad">{{ problem }}</p>
    <div class="row-actions">
      <button class="btn" type="button" :disabled="!canSend" @click="send('all-unsent')">
        {{ sendLabel }}
      </button>
      <button
        v-if="failedCount > 0"
        class="btn secondary"
        type="button"
        :disabled="sending || !!problem"
        @click="send('failed-only')"
      >
        Retry failed
      </button>
    </div>
    <p class="muted hint">
      Up to {{ MAX_BATCH_FILES }} files at a time, 512 MB each. If the other device is online it
      receives each file right away; otherwise the file waits on the server for up to 24 hours.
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
  transition:
    border-color 160ms ease,
    background 160ms ease;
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

.file-list {
  max-height: 16rem;
  overflow: auto;
}

.file-copy {
  min-width: 0;
}

.file-copy strong {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-list .failed strong,
.file-list .failed .muted {
  color: #9b2c2c;
}

.total {
  display: flex;
  justify-content: space-between;
  font-weight: 700;
}

.linkish {
  border: 0;
  background: transparent;
  color: var(--ember);
  font-weight: 600;
  cursor: pointer;
  padding: 0;
}

.linkish:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.hint {
  font-size: 0.9rem;
}
</style>
