<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { api } from '@/api/client'
import QrCode from '@/components/QrCode.vue'
import { errorMessage } from '@/lib/format'
import { hasPlatformAuthenticator } from '@/lib/webauthn'
import { useAuthStore } from '@/stores/auth'
import type { CreatePairingResponse } from '@/types/api'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

type Busy = 'create' | 'existing' | 'pairing' | 'recovery' | null
const busy = ref<Busy>(null)
const error = ref<string | null>(null)
const platformAvailable = ref(true)
const allowPasswordEnrollment = ref(true)
const panel = ref<'choose' | 'pairing' | 'recovery'>('choose')

const pairing = ref<CreatePairingResponse | null>(null)
const pairingStatus = ref<string | null>(null)
const secondsLeft = ref(0)
let pollTimer: number | null = null
let tickTimer: number | null = null

const recoveryCode = ref('')

const hasPasskey = computed(() => !!auth.user?.hasPasskey)
/** A password-only session may add a passkey unless the server turned that off. */
const canCreate = computed(() => allowPasswordEnrollment.value || !hasPasskey.value)

onMounted(async () => {
  platformAvailable.value = await hasPlatformAuthenticator()
  try {
    allowPasswordEnrollment.value = (await api.securitySummary()).allowPasswordEnrollment
  } catch {
    /* keep the default; the server enforces the policy anyway */
  }
})

onUnmounted(stopPairing)

async function done() {
  const redirect = route.query.redirect
  const target = typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//') ? redirect : '/'
  await router.replace(target)
}

async function run(kind: Exclude<Busy, null>, action: () => Promise<void>, fallback: string) {
  busy.value = kind
  error.value = null
  try {
    await action()
    await done()
  } catch (e) {
    error.value = errorMessage(e, fallback)
  } finally {
    busy.value = null
  }
}

function createPasskey() {
  return run('create', async () => {
    await auth.createPasskeyHere()
  }, 'Could not create a passkey')
}

function useExisting() {
  return run('existing', () => auth.useExistingPasskey(), 'No matching passkey was found')
}

// --- approve from another device --------------------------------------------------

async function startPairing() {
  panel.value = 'pairing'
  busy.value = 'pairing'
  error.value = null
  pairingStatus.value = 'pending'
  try {
    pairing.value = await auth.requestPairing()
    tick()
    tickTimer = window.setInterval(tick, 1000)
    pollTimer = window.setInterval(() => void poll(), 2500)
  } catch (e) {
    error.value = errorMessage(e, 'Could not start the approval request')
    pairingStatus.value = null
  } finally {
    busy.value = null
  }
}

function tick() {
  if (!pairing.value) return
  secondsLeft.value = Math.max(0, Math.round((Date.parse(pairing.value.expiresAt) - Date.now()) / 1000))
}

async function poll() {
  if (!pairing.value) return
  try {
    const status = await auth.pollPairing(pairing.value)
    pairingStatus.value = status
    if (status === 'approved') {
      stopPairing()
      await done()
    } else if (status !== 'pending') {
      stopPairing()
    }
  } catch (e) {
    error.value = errorMessage(e, 'Lost contact with the server')
    stopPairing()
  }
}

function stopPairing() {
  if (pollTimer) window.clearInterval(pollTimer)
  if (tickTimer) window.clearInterval(tickTimer)
  pollTimer = null
  tickTimer = null
}

function cancelPairing() {
  stopPairing()
  pairing.value = null
  pairingStatus.value = null
  panel.value = 'choose'
}

// --- recovery code ----------------------------------------------------------------

function redeem() {
  return run('recovery', () => auth.redeemRecoveryCode(recoveryCode.value.trim()), 'That recovery code did not work')
}

function logout() {
  stopPairing()
  auth.logout()
  void router.push({ name: 'login' })
}

function formatSeconds(total: number) {
  const m = Math.floor(total / 60)
  const s = total % 60
  return `${m}:${String(s).padStart(2, '0')}`
}
</script>

<template>
  <main class="shell setup">
    <section class="panel card">
      <p class="eyebrow">Signed in as {{ auth.user?.username }}</p>
      <h1 class="brand">Set up this browser</h1>
      <p class="lede muted">
        Before you can send and receive files here, add this browser to your devices. Pick whichever
        way works on this computer.
      </p>

      <p v-if="error" class="error" role="alert">{{ error }}</p>

      <template v-if="panel === 'choose'">
        <p v-if="!platformAvailable" class="hint">
          This computer has no built-in passkey support (common on Linux). In the browser prompt choose
          <strong>Use a phone or tablet</strong> and scan the QR code with your phone, insert a security
          key, or save the passkey in a password manager such as Google Password Manager, Bitwarden,
          1Password or Proton Pass. Or approve this browser from a device you already use.
        </p>

        <div class="options">
          <div class="option">
            <button class="btn" type="button" :disabled="!!busy || !canCreate" @click="createPasskey">
              {{
                busy === 'create'
                  ? 'Waiting for your passkey provider…'
                  : 'Create a passkey (this device, phone via QR, or password manager)'
              }}
            </button>
            <p v-if="!canCreate" class="muted small">
              Your account already has passkeys and adding one after a password sign-in is turned off.
              Use one of the other options.
            </p>
          </div>

          <div v-if="hasPasskey" class="option">
            <button class="btn secondary" type="button" :disabled="!!busy" @click="useExisting">
              {{ busy === 'existing' ? 'Waiting for your passkey…' : 'Use an existing passkey' }}
            </button>
            <p class="muted small">From your phone, security key or password manager.</p>
          </div>

          <div class="option">
            <button class="btn secondary" type="button" :disabled="!!busy" @click="startPairing">
              Approve from another signed-in device
            </button>
            <p class="muted small">Scan a QR code with a phone or computer you already use.</p>
          </div>

          <div class="option">
            <button class="btn secondary" type="button" :disabled="!!busy" @click="panel = 'recovery'">
              Use a recovery code
            </button>
          </div>
        </div>
      </template>

      <section v-else-if="panel === 'pairing'" class="pairing" aria-live="polite">
        <template v-if="pairing && pairingStatus === 'pending'">
          <p>
            On a device where you are already signed in, scan this code or open
            <strong>Security → Approve a new device</strong> and enter:
          </p>
          <p class="code">{{ pairing.code }}</p>
          <QrCode :value="pairing.approveUrl" :label="`Approval link for code ${pairing.code}`" />
          <p class="muted small">
            Waiting for approval… expires in {{ formatSeconds(secondsLeft) }}. Only approve if you see
            this same code on the other device.
          </p>
        </template>
        <p v-else-if="busy === 'pairing'" class="muted">Creating a request…</p>
        <p v-else-if="pairingStatus === 'denied'" class="error">The request was denied on your other device.</p>
        <p v-else-if="pairingStatus === 'expired' || pairingStatus === 'claimed'" class="error">
          The request expired. Start a new one.
        </p>
        <div class="row">
          <button
            v-if="pairingStatus && pairingStatus !== 'pending'"
            class="btn"
            type="button"
            @click="startPairing"
          >
            Try again
          </button>
          <button class="btn secondary" type="button" @click="cancelPairing">Back</button>
        </div>
      </section>

      <form v-else class="recovery" @submit.prevent="redeem">
        <div class="field">
          <label for="recovery-code">Recovery code</label>
          <input
            id="recovery-code"
            v-model="recoveryCode"
            autocomplete="one-time-code"
            placeholder="XXXXX-XXXXX"
            required
            maxlength="32"
          />
        </div>
        <p class="muted small">Each code works once. You can make new codes in Security settings afterwards.</p>
        <div class="row">
          <button class="btn" type="submit" :disabled="!!busy">
            {{ busy === 'recovery' ? 'Checking…' : 'Set up this browser' }}
          </button>
          <button class="btn secondary" type="button" @click="panel = 'choose'">Back</button>
        </div>
      </form>

      <button class="btn secondary logout" type="button" @click="logout">Log out</button>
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
  width: min(600px, 100%);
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

.options,
.option,
.pairing,
.recovery {
  display: grid;
  gap: 0.5rem;
}

.options {
  gap: 0.9rem;
}

.pairing {
  justify-items: center;
  text-align: center;
  gap: 0.9rem;
}

.code {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 2rem;
  letter-spacing: 0.15em;
  font-weight: 700;
}

.row {
  display: flex;
  gap: 0.6rem;
  flex-wrap: wrap;
}

.small {
  font-size: 0.88rem;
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

.logout {
  justify-self: start;
}
</style>
