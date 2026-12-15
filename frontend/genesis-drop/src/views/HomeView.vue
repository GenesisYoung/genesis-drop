<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'

import DeviceList from '@/components/DeviceList.vue'
import DropZone from '@/components/DropZone.vue'
import IncomingList from '@/components/IncomingList.vue'
import TransferHistory from '@/components/TransferHistory.vue'
import { useDeviceSocket } from '@/composables/useDeviceSocket'
import { errorMessage } from '@/lib/format'
import { useAuthStore } from '@/stores/auth'
import { useSessionStore } from '@/stores/session'

const auth = useAuthStore()
const session = useSessionStore()
const router = useRouter()
useDeviceSocket()

const loading = ref(true)
const error = ref<string | null>(null)

onMounted(async () => {
  try {
    await Promise.all([session.refreshDevices(), session.refreshTransfers()])
  } catch (e) {
    error.value = errorMessage(e, 'Could not load your devices and files')
  } finally {
    loading.value = false
  }
})

function showError(message: string) {
  error.value = message || null
}

function logout() {
  auth.logout()
  session.clearSessionLocal()
  void router.push({ name: 'login' })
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
        <RouterLink class="btn secondary" :to="{ name: 'security' }">Security</RouterLink>
        <button class="btn secondary" type="button" @click="logout">Log out</button>
      </div>
    </header>

    <p v-if="session.statusMessage" class="banner ok" aria-live="polite">{{ session.statusMessage }}</p>
    <p v-if="error" class="banner bad" role="alert">
      {{ error }}
      <button class="linkish" type="button" @click="error = null">Dismiss</button>
    </p>

    <p v-if="loading" class="muted">Loading your devices…</p>
    <template v-else>
      <section class="grid">
        <DropZone @error="showError" />
        <DeviceList @error="showError" />
      </section>
      <IncomingList @error="showError" />
      <TransferHistory @error="showError" />
    </template>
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

.brand {
  font-size: clamp(2rem, 4vw, 3rem);
  line-height: 1;
}

.top-actions {
  display: flex;
  gap: 0.7rem;
  align-items: center;
  flex-wrap: wrap;
}

.presence.live {
  color: var(--moss);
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

.linkish {
  margin-left: 0.6rem;
  border: 0;
  background: transparent;
  color: inherit;
  text-decoration: underline;
  cursor: pointer;
}
</style>
