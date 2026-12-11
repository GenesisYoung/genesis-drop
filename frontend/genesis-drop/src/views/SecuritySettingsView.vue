<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'

import { api } from '@/api/client'
import RecoveryCodesDialog from '@/components/RecoveryCodesDialog.vue'
import { errorMessage, formatDate } from '@/lib/format'
import { useAuthStore } from '@/stores/auth'
import { useSessionStore } from '@/stores/session'
import type {
  AuditEventResponse,
  CredentialResponse,
  RecoveryStatusResponse,
  SecuritySummary,
  SyncState,
} from '@/types/api'

const auth = useAuthStore()
const session = useSessionStore()
const router = useRouter()

const loading = ref(true)
const loadError = ref<string | null>(null)
const error = ref<string | null>(null)
const notice = ref<string | null>(null)
const busy = ref<string | null>(null)

const credentials = ref<CredentialResponse[]>([])
const recovery = ref<RecoveryStatusResponse | null>(null)
const summary = ref<SecuritySummary | null>(null)
const events = ref<AuditEventResponse[]>([])
const newCodes = ref<string[] | null>(null)
const approveCode = ref('')

const editing = ref<{ kind: 'credential' | 'device'; id: string; value: string } | null>(null)

const SYNC_LABELS: Record<SyncState, string> = {
  synced: 'Synced (password manager / cloud)',
  syncable: 'Can sync',
  'device-bound': 'On one device or security key',
  unknown: 'Added before this was recorded',
}

const BOUND_VIA: Record<string, string> = {
  passkey: 'passkey',
  approval: 'approved from another device',
  recovery: 'recovery code',
  legacy: 'older version (gets a device key at next passkey sign-in)',
}

const lowOnCodes = computed(() => (recovery.value?.remaining ?? 0) < 3)

onMounted(load)

async function load() {
  loading.value = true
  loadError.value = null
  try {
    const [c, r, s, e] = await Promise.all([
      api.listCredentials(),
      api.recoveryStatus(),
      api.securitySummary(),
      api.securityEvents(),
      session.refreshDevices(),
    ])
    credentials.value = c
    recovery.value = r
    summary.value = s
    events.value = e
  } catch (e) {
    loadError.value = errorMessage(e, 'Could not load your security settings')
  } finally {
    loading.value = false
  }
}

async function act(key: string, action: () => Promise<void>, fallback: string) {
  busy.value = key
  error.value = null
  notice.value = null
  try {
    await action()
  } catch (e) {
    error.value = errorMessage(e, fallback)
  } finally {
    busy.value = null
  }
}

// --- passkeys ---------------------------------------------------------------------

function addPasskey() {
  return act('add', async () => {
    const bound = await auth.createPasskeyHere()
    await auth.refreshUser()
    credentials.value = await api.listCredentials()
    notice.value = `Passkey added${bound.credential?.label ? `: ${bound.credential.label}` : ''}.`
  }, 'Could not add a passkey')
}

function startEdit(kind: 'credential' | 'device', id: string, value: string | null) {
  editing.value = { kind, id, value: value ?? '' }
}

function saveEdit() {
  const edit = editing.value
  if (!edit || !edit.value.trim()) return
  return act(`rename-${edit.id}`, async () => {
    if (edit.kind === 'credential') {
      const updated = await api.renameCredential(edit.id, edit.value.trim())
      credentials.value = credentials.value.map((c) => (c.id === edit.id ? updated : c))
    } else {
      await session.renameDevice(edit.id, edit.value.trim())
    }
    editing.value = null
  }, 'Could not rename')
}

function revokeCredential(credential: CredentialResponse) {
  const name = credential.label || 'this passkey'
  if (!confirm(`Remove ${name}? It will no longer sign in to Genesis Drop. (It may still appear in your password manager; you can delete it there.)`)) return
  return act(`revoke-${credential.id}`, async () => {
    await api.revokeCredential(credential.id)
    credentials.value = credentials.value.filter((c) => c.id !== credential.id)
    await auth.refreshUser()
  }, 'Could not remove the passkey')
}

// --- devices ----------------------------------------------------------------------

function revokeDevice(deviceId: string, name: string) {
  const self = deviceId === auth.deviceId
  const message = self
    ? `Remove this browser (${name}) from your devices? You will need to set it up again to use it.`
    : `Remove ${name}? It is signed out immediately and can no longer send or receive files.`
  if (!confirm(message)) return
  const alsoPasskeys = confirm(`Also remove the passkeys that were created on ${name}? Choose Cancel to keep them.`)
  return act(`device-${deviceId}`, async () => {
    await session.removeDevice(deviceId, alsoPasskeys)
    if (self) return // signed out; App.vue moves to the login screen
    if (alsoPasskeys) credentials.value = await api.listCredentials()
  }, 'Could not remove the device')
}

// --- recovery codes ---------------------------------------------------------------

function generateCodes() {
  if (recovery.value?.total && !confirm('Make new recovery codes? Your old codes stop working.')) return
  return act('codes', async () => {
    const res = await api.generateRecoveryCodes()
    newCodes.value = res.codes
    recovery.value = await api.recoveryStatus()
  }, 'Could not generate recovery codes')
}

function goApprove() {
  if (!approveCode.value.trim()) return
  void router.push({ name: 'approve', query: { c: approveCode.value.trim() } })
}
</script>

<template>
  <div class="shell security">
    <header class="topbar">
      <div>
        <p class="eyebrow">Signed in as {{ auth.user?.username }}</p>
        <h1 class="brand">Security</h1>
      </div>
      <RouterLink class="btn secondary" :to="{ name: 'home' }">Back to files</RouterLink>
    </header>

    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="notice" class="status">{{ notice }}</p>

    <p v-if="loading" class="muted">Loading…</p>
    <div v-else-if="loadError" class="panel pad">
      <p class="error">{{ loadError }}</p>
      <button class="btn" type="button" @click="load">Try again</button>
    </div>

    <template v-else>
      <section class="panel pad">
        <div class="section-head">
          <h2>Passkeys</h2>
          <button class="btn" type="button" :disabled="!!busy" @click="addPasskey">
            {{ busy === 'add' ? 'Waiting for your passkey provider…' : 'Add a passkey' }}
          </button>
        </div>
        <p class="muted">
          Passkeys sign you in. Keep at least two, for example one in your password manager and one on
          your phone or a security key.
        </p>
        <ul v-if="credentials.length">
          <li v-for="credential in credentials" :key="credential.id">
            <div class="grow">
              <form
                v-if="editing?.kind === 'credential' && editing.id === credential.id"
                class="inline-edit"
                @submit.prevent="saveEdit"
              >
                <input v-model="editing.value" maxlength="100" aria-label="Passkey name" required />
                <button class="btn" type="submit" :disabled="!!busy">Save</button>
                <button class="btn secondary" type="button" @click="editing = null">Cancel</button>
              </form>
              <strong v-else>{{ credential.label || 'Unnamed passkey' }}</strong>
              <p class="muted small">
                {{ SYNC_LABELS[credential.syncState] }} · added {{ formatDate(credential.createdAt) }} · last
                used {{ formatDate(credential.lastUsedAt) }}
                <template v-if="credential.deviceName"> · created on {{ credential.deviceName }}</template>
              </p>
            </div>
            <div class="row-actions">
              <button class="btn secondary" type="button" @click="startEdit('credential', credential.id, credential.label)">
                Rename
              </button>
              <button class="btn danger" type="button" :disabled="!!busy" @click="revokeCredential(credential)">
                Remove
              </button>
            </div>
          </li>
        </ul>
        <p v-else class="muted">No passkeys yet.</p>
      </section>

      <section class="panel pad">
        <div class="section-head">
          <h2>Devices</h2>
        </div>
        <ul>
          <li v-for="device in session.devices" :key="device.id">
            <div class="grow">
              <form
                v-if="editing?.kind === 'device' && editing.id === device.id"
                class="inline-edit"
                @submit.prevent="saveEdit"
              >
                <input v-model="editing.value" maxlength="100" aria-label="Device name" required />
                <button class="btn" type="submit" :disabled="!!busy">Save</button>
                <button class="btn secondary" type="button" @click="editing = null">Cancel</button>
              </form>
              <template v-else>
                <strong>{{ device.deviceName }}</strong>
                <span v-if="device.id === auth.deviceId" class="you">this browser</span>
              </template>
              <p class="muted small">
                Set up via {{ BOUND_VIA[device.boundVia] ?? device.boundVia }} · last seen
                {{ formatDate(device.lastSeenAt) }}
              </p>
            </div>
            <div class="row-actions">
              <button class="btn secondary" type="button" @click="startEdit('device', device.id, device.deviceName)">
                Rename
              </button>
              <button
                class="btn danger"
                type="button"
                :disabled="!!busy"
                @click="revokeDevice(device.id, device.deviceName)"
              >
                Remove
              </button>
            </div>
          </li>
        </ul>
      </section>

      <section class="panel pad">
        <h2>Approve a new device</h2>
        <p class="muted">
          On the new browser choose <strong>Approve from another signed-in device</strong>, then scan its QR
          code with this device or type the code here.
        </p>
        <form class="inline-edit" @submit.prevent="goApprove">
          <input v-model="approveCode" placeholder="XXXX-XXXX" maxlength="32" aria-label="Pairing code" />
          <button class="btn" type="submit">Continue</button>
        </form>
      </section>

      <section class="panel pad">
        <div class="section-head">
          <h2>Recovery codes</h2>
          <button class="btn" type="button" :disabled="!!busy" @click="generateCodes">
            {{ recovery?.total ? 'Make new codes' : 'Generate codes' }}
          </button>
        </div>
        <p class="muted">
          If you lose every device and passkey, sign in with your password and use one code to set up a new
          browser.
        </p>
        <p v-if="recovery" :class="{ warn: lowOnCodes }">
          <template v-if="recovery.total">
            {{ recovery.remaining }} of {{ recovery.total }} codes left (made {{ formatDate(recovery.generatedAt) }}).
          </template>
          <template v-else>You have no recovery codes yet.</template>
        </p>
        <RecoveryCodesDialog
          v-if="newCodes"
          :codes="newCodes"
          :username="auth.user?.username ?? ''"
          @close="newCodes = null"
        />
        <p v-if="summary && !summary.allowPasswordEnrollment" class="muted small">
          Adding a passkey after a password-only sign-in is turned off on this server, so recovery codes are
          your fallback.
        </p>
      </section>

      <section class="panel pad">
        <h2>Recent activity</h2>
        <ul v-if="events.length" class="events">
          <li v-for="(event, index) in events" :key="index">
            <div class="grow">
              <strong>{{ event.type.replace(/_/g, ' ').toLowerCase() }}</strong>
              <span v-if="event.detail" class="muted"> — {{ event.detail }}</span>
              <p class="muted small">{{ formatDate(event.createdAt) }} · {{ event.ipAddress ?? 'unknown address' }}</p>
            </div>
          </li>
        </ul>
        <p v-else class="muted">Nothing yet.</p>
      </section>
    </template>
  </div>
</template>

<style scoped>
.security {
  display: grid;
  gap: 1.1rem;
  animation: rise-in 420ms ease both;
}

.topbar {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  align-items: end;
  flex-wrap: wrap;
}

.eyebrow {
  text-transform: uppercase;
  letter-spacing: 0.14em;
  font-size: 0.72rem;
  font-weight: 700;
  color: var(--ember);
}

.brand {
  font-size: clamp(2rem, 4vw, 3rem);
  line-height: 1;
}

.pad {
  padding: 1.25rem;
  display: grid;
  gap: 0.8rem;
}

h2 {
  font-family: var(--font-display);
  font-size: 1.4rem;
}

.section-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 0.75rem;
  flex-wrap: wrap;
}

ul {
  list-style: none;
  padding: 0;
  display: grid;
  gap: 0.6rem;
}

li {
  display: flex;
  justify-content: space-between;
  gap: 0.8rem;
  align-items: center;
  padding-top: 0.7rem;
  border-top: 1px solid var(--line);
  flex-wrap: wrap;
}

li:first-child {
  border-top: 0;
  padding-top: 0;
}

.grow {
  flex: 1;
  min-width: 14rem;
}

.small {
  font-size: 0.86rem;
}

.row-actions,
.inline-edit {
  display: flex;
  gap: 0.5rem;
  align-items: center;
  flex-wrap: wrap;
}

.inline-edit input {
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.7);
  border-radius: 12px;
  padding: 0.6rem 0.8rem;
}

.you {
  margin-left: 0.45rem;
  font-size: 0.75rem;
  font-weight: 700;
  color: var(--ember);
  text-transform: uppercase;
  letter-spacing: 0.08em;
}

.btn.danger {
  background: transparent;
  color: #8f2f2f;
  border: 1px solid rgba(143, 47, 47, 0.28);
}

a.btn {
  text-decoration: none;
}

.status,
.error {
  padding: 0.7rem 1rem;
  border-radius: 12px;
}

.status {
  background: rgba(47, 154, 114, 0.12);
}

.error {
  background: rgba(155, 44, 44, 0.1);
  color: #9b2c2c;
}

.warn {
  color: #8a4b12;
  font-weight: 600;
}
</style>
