<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'

import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const busy = ref(false)
const error = ref<string | null>(null)

async function addPasskey() {
  busy.value = true
  error.value = null
  try {
    await auth.registerPasskeyForThisDevice()
    await router.replace({ name: 'home' })
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Could not create passkey'
  } finally {
    busy.value = false
  }
}

async function useExisting() {
  busy.value = true
  error.value = null
  try {
    await auth.unlockWithExistingPasskey()
    await router.replace({ name: 'home' })
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'No passkey available on this device'
  } finally {
    busy.value = false
  }
}

function logout() {
  auth.logout()
  void router.push({ name: 'login' })
}
</script>

<template>
  <main class="shell setup">
    <section class="panel card">
      <p class="eyebrow">Device identity</p>
      <h1 class="brand">Bind a passkey</h1>
      <p class="lede muted">
        Each device gets one passkey and one stable ID. New accounts must create a passkey here;
        returning accounts can unlock with a passkey already saved on this machine, or add a new
        one for this browser.
      </p>
      <p v-if="error" class="error">{{ error }}</p>
      <div class="actions">
        <button class="btn" type="button" :disabled="busy" @click="addPasskey">
          {{ busy ? 'Waiting for authenticator…' : 'Create passkey for this device' }}
        </button>
        <button class="btn secondary" type="button" :disabled="busy" @click="useExisting">
          Use existing passkey on this device
        </button>
        <button class="btn secondary" type="button" :disabled="busy" @click="logout">Log out</button>
      </div>
    </section>
  </main>
</template>

<style scoped>
.setup {
  min-height: 100vh;
  display: grid;
  place-items: center;
  animation: rise-in 420ms ease both;
}

.card {
  width: min(560px, 100%);
  padding: 2rem;
  display: grid;
  gap: 1rem;
}

.eyebrow {
  text-transform: uppercase;
  letter-spacing: 0.14em;
  font-size: 0.72rem;
  font-weight: 700;
  color: var(--ember);
}

.brand {
  font-family: var(--font-display);
  font-size: clamp(2rem, 5vw, 3rem);
  line-height: 1;
}

.actions {
  display: grid;
  gap: 0.7rem;
}

.error {
  color: #9b2c2c;
}
</style>
