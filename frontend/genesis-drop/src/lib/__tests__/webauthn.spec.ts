import { afterEach, describe, expect, it, vi } from 'vitest'

import { bytesToBase64Url } from '../base64url'
import { decodeCreationOptions, decodeRequestOptions, describeWebAuthnError, NO_AUTHENTICATOR_HINT } from '../webauthn'

const id = bytesToBase64Url(new Uint8Array([1, 2, 3, 4]))

describe('option decoding (fallback path)', () => {
  it('decodes creation options and never forwards transports', () => {
    const options = decodeCreationOptions({
      challenge: bytesToBase64Url(new Uint8Array([7, 7])),
      rp: { id: 'localhost', name: 'Genesis Drop' },
      user: { id, name: 'alice', displayName: 'alice' },
      pubKeyCredParams: [{ type: 'public-key', alg: -7 }],
      excludeCredentials: [{ type: 'public-key', id, transports: ['internal'] }],
      authenticatorSelection: { residentKey: 'preferred', userVerification: 'preferred' },
      attestation: 'none',
    })
    expect(Array.from(new Uint8Array(options.challenge as ArrayBuffer))).toEqual([7, 7])
    expect(Array.from(new Uint8Array(options.user.id as ArrayBuffer))).toEqual([1, 2, 3, 4])
    expect(options.excludeCredentials?.[0]).toEqual({ type: 'public-key', id: expect.any(Uint8Array) })
    expect(options.authenticatorSelection).not.toHaveProperty('authenticatorAttachment')
  })

  it('decodes request options', () => {
    const options = decodeRequestOptions({
      challenge: bytesToBase64Url(new Uint8Array([5])),
      rpId: 'localhost',
      allowCredentials: [{ type: 'public-key', id, transports: ['usb'] }],
      userVerification: 'preferred',
    })
    expect(options.allowCredentials?.[0]).not.toHaveProperty('transports')
    expect(options.userVerification).toBe('preferred')
  })
})

describe('describeWebAuthnError', () => {
  afterEach(() => vi.unstubAllGlobals())

  function domError(name: string, message = '') {
    const error = new Error(message)
    error.name = name
    return error
  }

  it('explains missing authenticators (Linux) and points to QR, keys and password managers', () => {
    vi.stubGlobal('window', { isSecureContext: true, location: { host: 'gdrop.example' } })
    vi.stubGlobal('PublicKeyCredential', class {})
    expect(describeWebAuthnError(domError('NotSupportedError'))).toBe(NO_AUTHENTICATOR_HINT)
    expect(describeWebAuthnError(domError('NotAllowedError'))).toContain('Use a phone or tablet')
    expect(describeWebAuthnError(domError('InvalidStateError'))).toContain('already holds a passkey')
    expect(describeWebAuthnError(domError('SecurityError'))).toContain('gdrop.example')
  })

  it('reports insecure contexts and unsupported browsers', () => {
    vi.stubGlobal('window', { isSecureContext: false, location: { host: 'x' } })
    expect(describeWebAuthnError(domError('NotAllowedError'))).toContain('HTTPS')
    vi.stubGlobal('window', { isSecureContext: true, location: { host: 'x' } })
    expect(describeWebAuthnError(domError('NotAllowedError'))).toContain('does not support passkeys')
  })
})
