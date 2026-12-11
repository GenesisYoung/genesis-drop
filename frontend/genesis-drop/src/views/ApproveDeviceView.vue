<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { api } from '@/api/client'
import { errorMessage, formatDate } from '@/lib/format'
import { assertPasskey } from '@/lib/webauthn'
import type { PairingLookupResponse } from '@/types/api'

/**
 * Runs on a device that is already signed in: shows what is asking to join and
 * approves it with a user-verifying passkey assertion (PIN / biometrics).
 */
const route = useRoute()
const router = useRouter()

const code = ref(typeof route.query.c === 'string' ? route.query.c : '')
const request = ref<PairingLookupResponse | null>(null)
const password = ref('')
const busy = ref<'lookup' | 'approve' | 'deny' | null>(null)
const error = ref<string | null>(null)
const result = ref<'approved' | 'denied' | null>(null)

onMounted(() => {
  if (code.value) void lookup()
})

async function lookup() {
  busy.value = 'lookup'
  error.value = null
  request.value = null
  try {
    request.value = await api.lookupPairing(code.value.trim())
    // Keep the code out of the address bar and browser history once it has been read.
    if (route.query.c) void router.replace({ query: {} })
  } catch (e) {
    error.value = errorMessage(e, 'No pending request with that code')
  } finally {
    busy.value = null
  }
}

async function approve() {
  if (!request.value) return
  busy.value = 'approve'
  error.value = null
  try {
    if (request.value.approvalMethod === 'passkey' && request.value.assertion) {
      const credential = await assertPasskey(request.value.assertion.publicKey)
      await api.approvePairing({ code: code.value.trim(), credential })
    } else {
      await api.approvePairing({ code: code.value.trim(), password: password.value })
    }
    result.value = 'approved'
  } catch (e) {
    error.value = errorMessage(e, 'Approval failed')
    // The assertion challenge is single use: fetch a fresh one for the next try.
    if (request.value?.approvalMethod === 'passkey') {
      try {
        request.value = await api.lookupPairing(code.value.trim())
      } catch {
        request.value = null
      }
    }
  } finally {
    busy.value = null
  }
}

async function deny() {
  busy.value = 'deny'
  error.value = null
  try {
    await api.denyPairing(code.value.trim())
    result.value = 'denied'
  } catch (e) {
    error.value = errorMessage(e, 'Could not deny the request')
  } finally {
    busy.value = null
  }
}
</script>

<template>
  <main class="shell approve">
    <section class="panel card">
      <p class="eyebrow">Security</p>
      <h1 class="brand">Approve a new device</h1>

      <p v-if="error" class="error" role="alert">{{ error }}</p>

      <template v-if="result === 'approved'">
        <p class="ok">Approved. The new browser will finish setting up by itself in a few seconds.</p>
        <RouterLink class="btn" :to="{ name: 'security' }">Back to security settings</RouterLink>
      </template>
      <template v-else-if="result === 'denied'">
        <p>Request denied. Nothing was added to your account.</p>
        <RouterLink class="btn" :to="{ name: 'home' }">Done</RouterLink>
      </template>

      <form v-else-if="!request" class="form" @submit.prevent="lookup">
        <p class="muted">Enter the code shown on the browser you want to add.</p>
        <div class="field">
          <label for="pair-code">Code</label>
          <input
            id="pair-code"
            v-model="code"
            autocomplete="off"
            placeholder="XXXX-XXXX"
            required
            maxlength="32"
          />
        </div>
        <div class="row">
          <button class="btn" type="submit" :disabled="!!busy">
            {{ busy === 'lookup' ? 'Looking up…' : 'Continue' }}
          </button>
          <RouterLink class="btn secondary" :to="{ name: 'home' }">Cancel</RouterLink>
        </div>
      </form>

      <template v-else>
        <div class="request">
          <p>
            <strong>{{ request.deviceName }}</strong> wants to join your account.
          </p>
          <dl>
            <dt>Requested</dt>
            <dd>{{ formatDate(request.createdAt) }}</dd>
            <dt>Expires</dt>
            <dd>{{ formatDate(request.expiresAt) }}</dd>
            <template v-if="request.ipAddress">
              <dt>Network address</dt>
              <dd>{{ request.ipAddress }}</dd>
            </template>
            <template v-if="request.userAgent">
              <dt>Browser</dt>
              <dd class="ua">{{ request.userAgent }}</dd>
            </template>
          </dl>
          <p class="warn">
            Approve only if you started this yourself and the code matches what that browser shows. An
            approved device can send and receive your files.
          </p>
        </div>

        <div v-if="request.approvalMethod === 'password'" class="field">
          <label for="approve-password">Confirm with your password</label>
          <input id="approve-password" v-model="password" type="password" autocomplete="current-password" />
        </div>

        <div class="row">
          <button
            class="btn"
            type="button"
            :disabled="!!busy || (request.approvalMethod === 'password' && !password)"
            @click="approve"
          >
            {{
              busy === 'approve'
                ? 'Confirming…'
                : request.approvalMethod === 'passkey'
                  ? 'Approve with passkey'
                  : 'Approve'
            }}
          </button>
          <button class="btn secondary" type="button" :disabled="!!busy" @click="deny">Deny</button>
        </div>
      </template>
    </section>
  </main>
</template>

<style scoped>
.approve {
  min-height: 100vh;
  display: grid;
  place-items: center;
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
  font-size: clamp(1.8rem, 4vw, 2.6rem);
  line-height: 1;
}

.form,
.request {
  display: grid;
  gap: 0.8rem;
}

dl {
  display: grid;
  grid-template-columns: auto 1fr;
  gap: 0.3rem 1rem;
  font-size: 0.92rem;
}

dt {
  color: var(--ink-soft);
}

.ua {
  word-break: break-word;
}

.row {
  display: flex;
  gap: 0.6rem;
  flex-wrap: wrap;
}

a.btn {
  text-decoration: none;
  text-align: center;
}

.warn {
  padding: 0.7rem 1rem;
  border-radius: 12px;
  background: rgba(196, 92, 38, 0.1);
  font-size: 0.92rem;
}

.error {
  color: #9b2c2c;
}

.ok {
  color: var(--moss);
  font-weight: 600;
}
</style>
