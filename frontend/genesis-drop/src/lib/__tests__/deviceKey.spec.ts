import { beforeEach, describe, expect, it } from 'vitest'

import { base64UrlToBytes } from '../base64url'
import {
  clearDeviceKey,
  deviceKeyRequest,
  deviceProofMessage,
  getOrCreateDeviceKey,
  loadDeviceKey,
  markBound,
  pairingClaimMessage,
  sign,
} from '../deviceKey'

// No IndexedDB in Node: this exercises the in-memory fallback.
describe('device key', () => {
  beforeEach(async () => {
    await clearDeviceKey()
  })

  it('uses the exact messages the server verifies', () => {
    expect(deviceProofMessage('dev-1', 'abc')).toBe('genesis-drop/device-proof/v1\ndev-1\nabc')
    expect(pairingClaimMessage('p-1', 'tok')).toBe('genesis-drop/pairing-claim/v1\np-1\ntok')
  })

  it('creates a non-extractable P-256 key and exports only the public key', async () => {
    const key = await getOrCreateDeviceKey()
    expect(key.privateKey.extractable).toBe(false)
    expect(key.deviceId).toBeNull()
    await expect(crypto.subtle.exportKey('pkcs8', key.privateKey)).rejects.toThrow()
    const request = await deviceKeyRequest('Linux Chrome', 1)
    expect(request).toMatchObject({ keyAlg: 'ES256', deviceName: 'Linux Chrome', deviceType: 1 })
    expect(request.publicKey).toBe(key.publicKey)
    // Same key on the next call.
    expect((await getOrCreateDeviceKey()).publicKey).toBe(key.publicKey)
  })

  it('signs in IEEE P1363 format that verifies against the exported public key', async () => {
    const key = await getOrCreateDeviceKey()
    const message = deviceProofMessage('dev-1', 'challenge')
    const signature = base64UrlToBytes(await sign(message))
    expect(signature.byteLength).toBe(64) // r || s, not DER
    const publicKey = await crypto.subtle.importKey(
      'spki',
      base64UrlToBytes(key.publicKey),
      { name: 'ECDSA', namedCurve: 'P-256' },
      false,
      ['verify'],
    )
    const ok = await crypto.subtle.verify(
      { name: 'ECDSA', hash: 'SHA-256' },
      publicKey,
      signature,
      new TextEncoder().encode(message),
    )
    expect(ok).toBe(true)
  })

  it('remembers the bound device id and forgets everything on clear', async () => {
    await getOrCreateDeviceKey()
    await markBound('dev-42')
    expect((await loadDeviceKey())?.deviceId).toBe('dev-42')
    await clearDeviceKey()
    expect(await loadDeviceKey()).toBeNull()
    await expect(sign('x')).rejects.toThrow()
  })
})
