<script setup lang="ts">
import { computed } from 'vue'

import { errorMessage, formatBytes, formatDate } from '@/lib/format'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
const emit = defineEmits<{ error: [message: string] }>()

const names = computed(() => new Map(session.devices.map((d) => [d.id, d.deviceName])))
const recent = computed(() => session.history.slice(0, 12))

function deviceName(id: string) {
  return names.value.get(id) ?? 'removed device'
}

async function remove(id: number) {
  try {
    await session.removeHistory(id)
  } catch (e) {
    emit('error', errorMessage(e, 'Could not delete the record'))
  }
}
</script>

<template>
  <section class="panel card-section">
    <h2>Recent transfers</h2>
    <ul v-if="recent.length" class="item-list">
      <li v-for="item in recent" :key="`${item.id}-${item.startTime}`">
        <div>
          <strong>{{ item.fileName }}</strong>
          <p class="muted">
            {{ deviceName(item.sourceDeviceId) }} → {{ deviceName(item.targetDeviceId) }} ·
            {{ item.status.toLowerCase() }} · {{ formatBytes(item.fileSize) }} · {{ formatDate(item.startTime) }}
          </p>
        </div>
        <button class="btn danger" type="button" @click="remove(item.id)">Delete</button>
      </li>
    </ul>
    <p v-else class="muted">No transfers yet.</p>
  </section>
</template>
