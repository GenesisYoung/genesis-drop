import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { ApiError, api, clearLegacyDeviceId, getLegacyDeviceId, getToken, setToken, tokenClaims } from '@/api/client'
import { clearDeviceKey, deviceKeyRequest, getOrCreateDeviceKey, loadDeviceKey, markBound, pairingClaimMessage, sign } from '@/lib/deviceKey'
import { assertPasskey, createPasskey, detectDeviceName, detectDeviceType } from '@/lib/webauthn'
import type { AuthResponse, CreatePairingResponse, UserResponse } from '@/types/api'

/** Renew a device-bound token this long before it expires. */
const RENEW_BEFORE_MS = 5 * 60 * 1000

/**
 * Who is signed in, and whether this browser is one of their devices.
 *
 * - signed out: no token
 * - signed in, `needsDevice`: password (or passkey without key) session; the setup
 *   screen binds this browser via passkey, pairing approval or a recovery code
 * - signed in with `deviceId`: the token carries this browser's device id, which the
 *   device key proved; everything works
 */
export const useAuthStore = defineStore('auth', () => {
  const user = ref<UserResponse | null>(null)
  const deviceId = ref<string | null>(null)
  const bootstrapped = ref(false)
  /** Shown once on the login screen (e.g. why this browser was signed out). */
  const notice = ref<string | null>(null)
  let renewTimer: number | null = null

  const isAuthenticated = computed(() => !!user.value)
  const needsDevice = computed(() => isAuthenticated.value && !deviceId.value)

  function scheduleRenewal(expiresAt: number | null) {
    if (renewTimer) window.clearTimeout(renewTimer)
    renewTimer = null
    if (!expiresAt || !deviceId.value) return
    const delay = Math.max(expiresAt - Date.now() - RENEW_BEFORE_MS, 30_000)
    renewTimer = window.setTimeout(() => void renew(), delay)
  }

  async function renew() {
    try {
      const session = await api.resumeDevice()
      await applyAuth(session.auth)
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) await handleDeviceRevoked()
    }
  }

  async function applyAuth(res: AuthResponse) {
    setToken(res.accessToken)
    user.value = res.user
    deviceId.value = res.deviceId
    if (res.deviceId) {
      await markBound(res.deviceId)
      clearLegacyDeviceId()
    }
    scheduleRenewal(Date.parse(res.expiresAt))
  }

  /** The server no longer knows this device (revoked): drop the key and the session's device. */
  async function forgetDevice() {
    await clearDeviceKey()
    deviceId.value = null
  }

  /**
   * The server rejected this device's token: the device was removed on another device
   * (or the session ended). The token is useless now, so sign out completely.
   */
  async function handleDeviceRevoked() {
    await clearDeviceKey()
    logout()
    notice.value = 'This browser was signed out or removed from your devices. Sign in to set it up again.'
  }

  /** After a password sign-in: if this browser is already a device, prove it and attach it. */
  async function attachExistingDevice(): Promise<boolean> {
    const key = await loadDeviceKey()
    if (!key?.deviceId) return false
    try {
      const session = await api.resumeDevice()
      await applyAuth(session.auth)
      return true
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) {
        await forgetDevice()
        return false
      }
      throw e
    }
  }

  async function bootstrap() {
    try {
      const token = getToken()
      if (!token) return
      try {
        user.value = await api.me()
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) {
          // Expired or revoked. Renewal needs a valid token, so start over at the
          // login screen; signing in again resumes this browser's device.
          setToken(null)
          user.value = null
          return
        }
        throw e
      }
      const claims = tokenClaims(token)
      const key = await loadDeviceKey()
      if (claims?.did && key?.deviceId === claims.did) {
        deviceId.value = claims.did
        scheduleRenewal(claims.exp ? claims.exp * 1000 : null)
      } else {
        deviceId.value = null
        await attachExistingDevice()
      }
    } finally {
      bootstrapped.value = true
    }
  }

  async function login(username: string, password: string) {
    await applyAuth(await api.login(username, password))
    await attachExistingDevice()
  }

  async function register(username: string, password: string) {
    await applyAuth(await api.register(username, password))
  }

  /** Discoverable passkey sign-in; binds this browser (or upgrades its legacy device). */
  async function loginWithPasskey(username?: string) {
    const options = await api.loginOptions(username)
    const credential = await assertPasskey(options.publicKey)
    const key = await loadDeviceKey()
    const bound = await api.finishLogin({
      credential,
      // An already-bound browser is attached by proof below instead of a new device.
      device: key?.deviceId ? undefined : await deviceKeyRequest(detectDeviceName(), detectDeviceType()),
      legacyDeviceId: getLegacyDeviceId(),
    })
    await applyAuth(bound.auth)
    if (!deviceId.value) await attachExistingDevice()
  }

  /** Create a passkey. Binds this browser when it is not a device yet. */
  async function createPasskeyHere(label?: string) {
    const options = await api.registrationOptions()
    const credential = await createPasskey(options.publicKey)
    const bound = await api.finishRegistration({
      credential,
      label,
      device: deviceId.value ? undefined : await deviceKeyRequest(detectDeviceName(), detectDeviceType()),
    })
    await applyAuth(bound.auth)
    return bound
  }

  /** From the setup screen: confirm with a passkey the account already has. */
  async function useExistingPasskey() {
    const options = await api.assertionOptions()
    const credential = await assertPasskey(options.publicKey)
    const bound = await api.finishAssertion({
      credential,
      device: await deviceKeyRequest(detectDeviceName(), detectDeviceType()),
      legacyDeviceId: getLegacyDeviceId(),
    })
    await applyAuth(bound.auth)
  }

  async function redeemRecoveryCode(code: string) {
    const session = await api.redeemRecoveryCode(code, await deviceKeyRequest(detectDeviceName(), detectDeviceType()))
    await applyAuth(session.auth)
  }

  // --- pairing (this browser asks a signed-in device for approval) ---------------

  async function requestPairing(): Promise<CreatePairingResponse> {
    await getOrCreateDeviceKey()
    return api.createPairing(await deviceKeyRequest(detectDeviceName(), detectDeviceType()))
  }

  /** One poll. Returns the status; on approval this browser is bound and signed in. */
  async function pollPairing(pairing: CreatePairingResponse) {
    const signature = await sign(pairingClaimMessage(pairing.pairingId, pairing.pollToken))
    const result = await api.claimPairing({ pairingId: pairing.pairingId, pollToken: pairing.pollToken, signature })
    if (result.status === 'approved' && result.auth) await applyAuth(result.auth)
    return result.status
  }

  function consumeNotice() {
    const value = notice.value
    notice.value = null
    return value
  }

  function logout() {
    if (renewTimer) window.clearTimeout(renewTimer)
    renewTimer = null
    setToken(null)
    user.value = null
    deviceId.value = null
    // The device key stays: signing in again on this browser resumes the same device.
  }

  async function refreshUser() {
    user.value = await api.me()
  }

  return {
    user,
    deviceId,
    bootstrapped,
    isAuthenticated,
    needsDevice,
    bootstrap,
    login,
    register,
    loginWithPasskey,
    createPasskeyHere,
    useExistingPasskey,
    redeemRecoveryCode,
    requestPairing,
    pollPairing,
    forgetDevice,
    handleDeviceRevoked,
    consumeNotice,
    logout,
    refreshUser,
  }
})
