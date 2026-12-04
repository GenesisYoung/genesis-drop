import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { api, getToken, setStoredDeviceId, setToken } from '@/api/client'
import { assertPasskey, createPasskey, detectDeviceName, detectDeviceType } from '@/lib/webauthn'
import type { UserResponse } from '@/types/api'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<UserResponse | null>(null)
  const bootstrapped = ref(false)
  const error = ref<string | null>(null)
  const passkeyRequired = ref(false)

  const isAuthenticated = computed(() => !!user.value && !!getToken())
  const needsPasskey = computed(() => isAuthenticated.value && passkeyRequired.value)

  async function bootstrap() {
    error.value = null
    const token = getToken()
    if (!token) {
      user.value = null
      passkeyRequired.value = false
      bootstrapped.value = true
      return
    }
    try {
      user.value = await api.me()
      // Device binding is confirmed by session store / passkey setup route.
      passkeyRequired.value = !localStorage.getItem('gd.deviceId')
    } catch {
      setToken(null)
      setStoredDeviceId(null)
      user.value = null
      passkeyRequired.value = false
    } finally {
      bootstrapped.value = true
    }
  }

  async function applyAuth(res: {
    accessToken: string
    user: UserResponse
    passkeyRequired: boolean
    deviceId: string | null
  }) {
    setToken(res.accessToken)
    user.value = res.user
    passkeyRequired.value = res.passkeyRequired || !res.deviceId
    if (res.deviceId) {
      setStoredDeviceId(res.deviceId)
      passkeyRequired.value = false
    }
  }

  async function login(username: string, password: string) {
    error.value = null
    const res = await api.login(username, password)
    await applyAuth(res)
  }

  async function register(username: string, password: string) {
    error.value = null
    const res = await api.register(username, password)
    await applyAuth(res)
  }

  async function registerPasskeyForThisDevice() {
    const options = await api.webauthnRegisterOptions()
    const credential = await createPasskey(options.publicKey)
    const bound = await api.webauthnRegister({
      credential,
      deviceName: detectDeviceName(),
      deviceType: detectDeviceType(),
    })
    await applyAuth(bound.auth)
    return bound.device
  }

  async function unlockWithExistingPasskey() {
    const options = await api.webauthnAssertOptions()
    const credential = await assertPasskey(options.publicKey)
    const bound = await api.webauthnAssert(credential)
    await applyAuth(bound.auth)
    return bound.device
  }

  async function loginWithPasskey(username: string) {
    error.value = null
    const options = await api.webauthnLoginOptions(username)
    const credential = await assertPasskey(options.publicKey)
    const bound = await api.webauthnLogin(credential)
    await applyAuth(bound.auth)
    return bound.device
  }

  function logout() {
    setToken(null)
    setStoredDeviceId(null)
    user.value = null
    passkeyRequired.value = false
  }

  return {
    user,
    bootstrapped,
    error,
    passkeyRequired,
    isAuthenticated,
    needsPasskey,
    bootstrap,
    login,
    register,
    registerPasskeyForThisDevice,
    unlockWithExistingPasskey,
    loginWithPasskey,
    logout,
  }
})
