<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'

import { hasPlatformAuthenticator } from '@/lib/webauthn'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const busy = ref(false)
const error = ref<string | null>(null)
const platformAvailable = ref(true)

onMounted(async () => {
  platformAvailable.value = await hasPlatformAuthenticator()
})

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
      <h1 class="brand">Set up this browser</h1>
      <p class="lede muted">
        Confirm it’s you with a passkey to register this browser as one of your devices. The passkey
        can be on this computer, on your phone (scan a QR code), on a security key, or in a password
        manager.
      </p>
      <p v-if="!platformAvailable" class="hint">
        This computer has no built-in passkey support (common on Linux). In the browser prompt,
        choose <strong>Use a phone or tablet</strong> and scan the QR code, insert a security key,
        or save the passkey in a password manager such as Google Password Manager, Bitwarden,
        1Password or Proton Pass.
      </p>
      <p v-if="error" class="error">{{ error }}</p>
      <div class="actions">
        <button class="btn" type="button" :disabled="busy" @click="addPasskey">
          {{ busy ? 'Waiting for authenticator…' : 'Create a passkey (this device, phone via QR, or password manager)' }}
        </button>
        <button class="btn secondary" type="button" :disabled="busy" @click="useExisting">
          Use an existing passkey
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

.hint {
  padding: 0.75rem 1rem;
  border-radius: 12px;
  background: rgba(196, 92, 38, 0.1);
  font-size: 0.95rem;
}
</style>
