<script setup lang="ts">
import { ref } from 'vue'

import { api, saveBlob } from '@/api/client'
import { errorMessage, formatBytes, formatDate } from '@/lib/format'
import {
  anchorWriter,
  chooseWriter,
  describeSaveResult,
  isSaveCancelled,
  saveAll,
  type SaveFailure,
} from '@/lib/saveBatch'
import { useSessionStore } from '@/stores/session'

/** Files waiting on the server for this device, and files received live this session. */
const session = useSessionStore()
const emit = defineEmits<{ error: [message: string] }>()
const working = ref<'download' | 'save' | null>(null)

async function guard(action: () => Promise<void>, fallback: string) {
  try {
    await action()
  } catch (error) {
    emit('error', errorMessage(error, fallback))
  }
}

function download(id: number, fileName: string) {
  return guard(async () => {
    await api.downloadIncoming(id, fileName)
    await session.refreshTransfers()
  }, 'Download failed')
}

function keepUnsaved(failures: SaveFailure[]) {
  for (const failure of failures) {
    if (!failure.blob) continue
    session.addInboundFile({ fileName: failure.name, blob: failure.blob })
  }
}

async function downloadAll() {
  if (working.value || session.pending.length === 0) return
  const items = session.pending.map((item) => ({
    id: item.incomingTransferId || item.id,
    name: item.fileName,
  }))
  working.value = 'download'
  try {
    const write = await chooseWriter(anchorWriter(saveBlob))
    const result = await saveAll(
      items.map((item) => ({
        name: item.name,
        load: () => api.readIncoming(item.id),
      })),
      write,
      (index, total, name) => {
        session.statusMessage = `Downloading ${name} (${index + 1} of ${total})…`
      },
    )
    keepUnsaved(result.failed)
    session.statusMessage = describeSaveResult('Downloaded', result.saved, result.failed.length)
    const firstFailure = result.failed[0]
    if (result.saved === 0 && firstFailure) emit('error', firstFailure.error)
    else if (result.failed.length === 0) emit('error', '')
    await session.refreshTransfers()
  } catch (error) {
    if (!isSaveCancelled(error)) emit('error', errorMessage(error, 'Download failed'))
  } finally {
    working.value = null
  }
}

async function saveAllLive() {
  if (working.value || session.inboundFiles.length === 0) return
  const items = session.inboundFiles.map((file) => ({ name: file.fileName, blob: file.blob }))
  working.value = 'save'
  try {
    const write = await chooseWriter(anchorWriter(saveBlob))
    const result = await saveAll(
      items.map((item) => ({
        name: item.name,
        load: async () => item.blob,
      })),
      write,
      (index, total, name) => {
        session.statusMessage = `Saving ${name} (${index + 1} of ${total})…`
      },
    )
    session.statusMessage = describeSaveResult('Saved', result.saved, result.failed.length)
    const firstFailure = result.failed[0]
    if (result.saved === 0 && firstFailure) emit('error', firstFailure.error)
    else if (result.failed.length === 0) emit('error', '')
  } catch (error) {
    if (!isSaveCancelled(error)) emit('error', errorMessage(error, 'Could not save the files'))
  } finally {
    working.value = null
  }
}
</script>

<template>
  <section class="panel card-section">
    <div class="section-head">
      <h2>Incoming</h2>
      <button
        class="btn secondary"
        type="button"
        :disabled="session.loadingTransfers || working !== null"
        @click="guard(session.refreshTransfers, 'Could not load transfers')"
      >
        {{ session.loadingTransfers ? 'Loading…' : 'Refresh' }}
      </button>
    </div>

    <div class="split">
      <div>
        <div class="subhead">
          <h3>Waiting on the server</h3>
          <button
            v-if="session.pending.length"
            class="btn secondary"
            type="button"
            :disabled="working !== null"
            title="Saves every waiting file. This browser may ask you to choose a folder so they can all be written."
            @click="downloadAll"
          >
            {{ working === 'download' ? 'Downloading…' : 'Download all' }}
          </button>
        </div>
        <ul v-if="session.pending.length" class="item-list">
          <li v-for="item in session.pending" :key="item.id">
            <div>
              <strong>{{ item.fileName }}</strong>
              <p class="muted">
                {{ formatBytes(item.fileSize) }}
                <template v-if="item.expiresAt"> · until {{ formatDate(item.expiresAt) }}</template>
              </p>
            </div>
            <div class="row-actions">
              <button
                class="btn secondary"
                type="button"
                :disabled="working !== null"
                @click="download(item.incomingTransferId || item.id, item.fileName)"
              >
                Download
              </button>
              <button
                class="btn danger"
                type="button"
                :disabled="working !== null"
                @click="guard(() => session.removeIncoming(item.incomingTransferId || item.id), 'Could not delete the file')"
              >
                Delete
              </button>
            </div>
          </li>
        </ul>
        <p v-else class="muted">Nothing waiting.</p>
      </div>

      <div>
        <div class="subhead">
          <h3>Received live</h3>
          <button
            v-if="session.inboundFiles.length"
            class="btn secondary"
            type="button"
            :disabled="working !== null"
            title="Saves every file received live. This browser may ask you to choose a folder so they can all be written."
            @click="saveAllLive"
          >
            {{ working === 'save' ? 'Saving…' : 'Save all' }}
          </button>
        </div>
        <ul v-if="session.inboundFiles.length" class="item-list">
          <li
            v-for="(file, index) in session.inboundFiles"
            :key="file.transferId ?? `${file.fileName}-${index}`"
          >
            <div>
              <strong>{{ file.fileName }}</strong>
              <p class="muted">{{ formatBytes(file.blob.size) }}</p>
            </div>
            <div class="row-actions">
              <button
                class="btn secondary"
                type="button"
                :disabled="working !== null"
                @click="saveBlob(file.blob, file.fileName)"
              >
                Save again
              </button>
              <button
                class="btn danger"
                type="button"
                :disabled="working !== null"
                @click="session.removeInboundLocal(index)"
              >
                Remove
              </button>
            </div>
          </li>
        </ul>
        <p v-else class="muted">Files sent while this page is open appear here.</p>
      </div>
    </div>
  </section>
</template>

<style scoped>
.split {
  display: grid;
  gap: 1.25rem;
}

.subhead {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 0.6rem;
  margin-bottom: 0.6rem;
}

.subhead h3 {
  margin: 0;
}

@media (min-width: 800px) {
  .split {
    grid-template-columns: 1fr 1fr;
  }
}
</style>
