<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { errorMessage } from '@/lib/format'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const mode = ref<'login' | 'register'>('login')
const username = ref('')
const password = ref('')
const busy = ref<'password' | 'passkey' | null>(null)
const error = ref<string | null>(auth.consumeNotice())

function redirectTarget() {
  const redirect = route.query.redirect
  return typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//') ? redirect : '/'
}

async function goNext() {
  if (auth.needsDevice) {
    await router.replace({ name: 'setup-device', query: { redirect: redirectTarget() } })
    return
  }
  await router.replace(redirectTarget())
}

async function submit() {
  busy.value = 'password'
  error.value = null
  try {
    if (mode.value === 'login') await auth.login(username.value.trim(), password.value)
    else await auth.register(username.value.trim(), password.value)
    await goNext()
  } catch (e) {
    error.value = errorMessage(e, 'Something went wrong')
  } finally {
    busy.value = null
  }
}

/** Username is optional: without it the browser lists every passkey it has for this site. */
async function passkeyLogin() {
  busy.value = 'passkey'
  error.value = null
  try {
    await auth.loginWithPasskey(username.value.trim() || undefined)
    await goNext()
  } catch (e) {
    error.value = errorMessage(e, 'Passkey sign-in failed')
  } finally {
    busy.value = null
  }
}
</script>

<template>
  <main class="auth-page">
    <section class="hero panel">
      <p class="eyebrow">Cross-device delivery</p>
      <h1 class="brand">Genesis Drop</h1>
      <p class="lede">
        Send files between your own devices. Sign in with a passkey stored on this computer, your
        phone, a security key or a password manager. Each browser you set up becomes one of your
        devices.
      </p>
      <div class="orbit" aria-hidden="true">
        <span class="node n1"></span>
        <span class="node n2"></span>
        <span class="node n3"></span>
        <span class="beam"></span>
      </div>
    </section>

    <section class="form-panel panel">
      <div class="tabs">
        <button class="tab" :class="{ active: mode === 'login' }" type="button" @click="mode = 'login'">
          Log in
        </button>
        <button
          class="tab"
          :class="{ active: mode === 'register' }"
          type="button"
          @click="mode = 'register'"
        >
          Create account
        </button>
      </div>

      <form class="form" @submit.prevent="submit">
        <div class="field">
          <label for="username">Username</label>
          <input
            id="username"
            v-model="username"
            autocomplete="username webauthn"
            required
            minlength="3"
            maxlength="50"
          />
        </div>
        <div class="field">
          <label for="password">Password</label>
          <input
            id="password"
            v-model="password"
            type="password"
            autocomplete="current-password"
            required
            minlength="8"
            maxlength="72"
          />
        </div>
        <p v-if="error" class="error">{{ error }}</p>
        <button class="btn" type="submit" :disabled="!!busy">
          {{
            busy === 'password'
              ? 'Working…'
              : mode === 'login'
                ? 'Log in with password'
                : 'Create account'
          }}
        </button>
        <template v-if="mode === 'login'">
          <div class="divider"><span>or</span></div>
          <button class="btn secondary" type="button" :disabled="!!busy" @click="passkeyLogin">
            {{ busy === 'passkey' ? 'Waiting for your passkey…' : 'Sign in with a passkey' }}
          </button>
          <p class="hint muted">
            No username needed for passkeys. On a computer without built-in passkeys (for example
            Linux), pick <strong>Use a phone or tablet</strong> in the prompt and scan the QR code, or
            use your password manager or security key.
          </p>
        </template>
        <p v-else class="hint muted">
          Next you’ll set up this browser as your first device, with a passkey on this computer, on
          your phone (QR code) or in your password manager.
        </p>
      </form>
    </section>
  </main>
</template>

<style scoped>
.auth-page {
  width: min(980px, calc(100% - 2rem));
  margin: 0 auto;
  min-height: 100vh;
  display: grid;
  gap: 1.25rem;
  align-content: center;
  padding: 2rem 0;
  animation: rise-in 480ms ease both;
}

@media (min-width: 900px) {
  .auth-page {
    grid-template-columns: 1.2fr 0.9fr;
  }
}

.hero {
  position: relative;
  overflow: hidden;
  padding: 2.4rem;
  min-height: 360px;
}

.eyebrow {
  text-transform: uppercase;
  letter-spacing: 0.16em;
  font-size: 0.72rem;
  font-weight: 700;
  color: var(--ember);
  margin-bottom: 0.8rem;
}

.brand {
  font-size: clamp(2.6rem, 6vw, 4.4rem);
  line-height: 0.95;
  margin-bottom: 1rem;
}

.lede {
  max-width: 28rem;
  color: var(--ink-soft);
  font-size: 1.05rem;
}

.orbit {
  position: absolute;
  inset: auto -10% -18% auto;
  width: 280px;
  height: 280px;
  border: 1px dashed rgba(31, 106, 79, 0.35);
  border-radius: 50%;
  animation: pulse-line 3.2s ease-in-out infinite;
}

.node {
  position: absolute;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  background: var(--moss);
}

.n1 {
  top: 18%;
  left: 20%;
}
.n2 {
  top: 62%;
  right: 18%;
  background: var(--ember);
}
.n3 {
  bottom: 18%;
  left: 46%;
  background: var(--ink);
}
.beam {
  position: absolute;
  inset: 40% 20%;
  border-top: 2px solid rgba(196, 92, 38, 0.45);
  transform: rotate(-18deg);
}

.form-panel {
  padding: 1.6rem;
  align-self: center;
}

.tabs {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.4rem;
  margin-bottom: 1.2rem;
}

.tab {
  border: 0;
  background: transparent;
  padding: 0.7rem;
  border-radius: 999px;
  cursor: pointer;
  font-weight: 600;
  color: var(--ink-soft);
}

.tab.active {
  background: rgba(16, 35, 28, 0.08);
  color: var(--ink);
}

.form {
  display: grid;
  gap: 0.9rem;
}

.error {
  color: #9b2c2c;
  font-size: 0.92rem;
}

.hint {
  font-size: 0.9rem;
}

.divider {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  color: var(--ink-soft);
  font-size: 0.85rem;
}

.divider::before,
.divider::after {
  content: '';
  flex: 1;
  border-top: 1px solid var(--line);
}
</style>
