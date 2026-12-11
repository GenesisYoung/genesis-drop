<script setup lang="ts">
import { api, saveBlob } from '@/api/client'
import { errorMessage, formatBytes, formatDate } from '@/lib/format'
import { useSessionStore } from '@/stores/session'

/** Files waiting on the server for this device, and files received live this session. */
const session = useSessionStore()
const emit = defineEmits<{ error: [message: string] }>()

async function guard(action: () => Promise<void>, fallback: string) {
  try {
    await action()
  } catch (e) {
    emit('error', errorMessage(e, fallback))
  }
}

function download(id: number, fileName: string) {
  return guard(async () => {
    await api.downloadIncoming(id, fileName)
    await session.refreshTransfers()
  }, 'Download failed')
}
</script>

<template>
  <section class="panel card-section">
    <div class="section-head">
      <h2>Incoming</h2>
      <button
        class="btn secondary"
        type="button"
        :disabled="session.loadingTransfers"
        @click="guard(session.refreshTransfers, 'Could not load transfers')"
      >
        {{ session.loadingTransfers ? 'Loading…' : 'Refresh' }}
      </button>
    </div>

    <div class="split">
      <div>
        <h3>Waiting on the server</h3>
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
                @click="download(item.incomingTransferId || item.id, item.fileName)"
              >
                Download
              </button>
              <button
                class="btn danger"
                type="button"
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
        <h3>Received live</h3>
        <ul v-if="session.inboundFiles.length" class="item-list">
          <li v-for="(file, index) in session.inboundFiles" :key="`${file.fileName}-${index}`">
            <div>
              <strong>{{ file.fileName }}</strong>
              <p class="muted">{{ formatBytes(file.blob.size) }}</p>
            </div>
            <div class="row-actions">
              <button class="btn secondary" type="button" @click="saveBlob(file.blob, file.fileName)">
                Save again
              </button>
              <button class="btn danger" type="button" @click="session.removeInboundLocal(index)">Remove</button>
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

.split h3 {
  margin-bottom: 0.6rem;
}

@media (min-width: 800px) {
  .split {
    grid-template-columns: 1fr 1fr;
  }
}
</style>
