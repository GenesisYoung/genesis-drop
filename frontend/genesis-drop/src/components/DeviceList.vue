<script setup lang="ts">
import { RouterLink } from 'vue-router'

import { errorMessage } from '@/lib/format'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
const emit = defineEmits<{ error: [message: string] }>()

async function refresh() {
  try {
    await session.refreshDevices()
  } catch (e) {
    emit('error', errorMessage(e, 'Could not load devices'))
  }
}
</script>

<template>
  <article class="panel card-section">
    <div class="section-head">
      <h2>Your devices</h2>
      <button class="btn secondary" type="button" :disabled="session.loadingDevices" @click="refresh">
        {{ session.loadingDevices ? 'Loading…' : 'Refresh' }}
      </button>
    </div>
    <ul class="item-list">
      <li v-for="device in session.devices" :key="device.id">
        <div>
          <strong>{{ device.deviceName }}</strong>
          <span v-if="device.id === session.currentDeviceId" class="you">this browser</span>
        </div>
        <span class="presence">
          <span class="dot" :class="device.online ? 'on' : 'off'"></span>
          {{ device.online ? 'Online' : 'Offline' }}
        </span>
      </li>
    </ul>
    <p v-if="!session.otherDevices.length" class="muted">
      To add another device, sign in there and choose <strong>Approve from another signed-in device</strong>,
      or use a passkey.
    </p>
    <RouterLink class="btn secondary" :to="{ name: 'security' }">Manage devices and passkeys</RouterLink>
  </article>
</template>

<style scoped>
.you {
  margin-left: 0.45rem;
  font-size: 0.75rem;
  font-weight: 700;
  color: var(--ember);
  text-transform: uppercase;
  letter-spacing: 0.08em;
}
</style>
