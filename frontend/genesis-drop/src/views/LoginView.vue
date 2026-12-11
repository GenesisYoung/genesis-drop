<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const mode = ref<'login' | 'register'>('login')
const username = ref('')
const password = ref('')
const busy = ref(false)
const error = ref<string | null>(null)

async function goNext() {
  if (auth.needsPasskey) {
    await router.replace({ name: 'setup-passkey' })
    return
  }
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  await router.replace(redirect)
}

async function submit() {
  busy.value = true
  error.value = null
  try {
    if (mode.value === 'login') await auth.login(username.value, password.value)
    else await auth.register(username.value, password.value)
    await goNext()
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Something went wrong'
  } finally {
    busy.value = false
  }
}

async function passkeyLogin() {
  if (!username.value.trim()) {
    error.value = 'Enter your username first'
    return
  }
  busy.value = true
  error.value = null
  try {
    await auth.loginWithPasskey(username.value.trim())
    await goNext()
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Passkey login failed'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <main class="auth-page">
    <section class="hero panel">
      <p class="eyebrow">Cross-device delivery</p>
      <h1 class="brand">Genesis Drop</h1>
      <p class="lede">
        Sign in on every machine you use. Passkeys can live on this computer, your phone, a security
        key or a password manager — and each browser keeps its own stable device ID.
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
          <input id="username" v-model="username" autocomplete="username" required minlength="3" />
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
          />
        </div>
        <p v-if="error" class="error">{{ error }}</p>
        <button class="btn" type="submit" :disabled="busy">
          {{
            busy
              ? 'Working…'
              : mode === 'login'
                ? 'Continue'
                : 'Create account & set passkey'
          }}
        </button>
        <button
          v-if="mode === 'login'"
          class="btn secondary"
          type="button"
          :disabled="busy"
          @click="passkeyLogin"
        >
          Log in with passkey
        </button>
        <p v-if="mode === 'register'" class="hint muted">
          After creating your account you’ll set up a passkey — on this computer, on your phone via QR
          code, or in your password manager.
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
</style>
