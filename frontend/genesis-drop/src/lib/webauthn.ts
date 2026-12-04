function bufferToBase64Url(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer)
  let binary = ''
  bytes.forEach((b) => {
    binary += String.fromCharCode(b)
  })
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '')
}

function base64UrlToBuffer(value: string): ArrayBuffer {
  const padded = value.replace(/-/g, '+').replace(/_/g, '/')
  const pad = padded.length % 4 === 0 ? '' : '='.repeat(4 - (padded.length % 4))
  const binary = atob(padded + pad)
  const bytes = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i)
  return bytes.buffer
}

function normalizeCreationOptions(publicKey: Record<string, unknown>): PublicKeyCredentialCreationOptions {
  const user = publicKey.user as Record<string, unknown>
  const exclude = (publicKey.excludeCredentials as Array<Record<string, unknown>> | undefined) ?? []
  const base = publicKey as unknown as PublicKeyCredentialCreationOptions
  return {
    ...base,
    challenge: base64UrlToBuffer(publicKey.challenge as string),
    user: {
      ...(user as unknown as PublicKeyCredentialUserEntity),
      id: base64UrlToBuffer(user.id as string),
    },
    excludeCredentials: exclude.map((cred) => ({
      type: 'public-key' as const,
      id: base64UrlToBuffer(cred.id as string),
      transports: cred.transports as AuthenticatorTransport[] | undefined,
    })),
  }
}

function normalizeRequestOptions(publicKey: Record<string, unknown>): PublicKeyCredentialRequestOptions {
  const allow = (publicKey.allowCredentials as Array<Record<string, unknown>> | undefined) ?? []
  const base = publicKey as unknown as PublicKeyCredentialRequestOptions
  return {
    ...base,
    challenge: base64UrlToBuffer(publicKey.challenge as string),
    allowCredentials: allow.map((cred) => ({
      type: 'public-key' as const,
      id: base64UrlToBuffer(cred.id as string),
      transports: cred.transports as AuthenticatorTransport[] | undefined,
    })),
  }
}

export function detectDeviceName() {
  const ua = navigator.userAgent
  if (/iPhone|iPad/.test(ua)) return 'iOS Safari'
  if (/Android/.test(ua)) return 'Android Browser'
  if (/Mac/.test(ua)) return 'Mac Browser'
  if (/Windows/.test(ua)) return 'Windows Browser'
  return 'Web Browser'
}

export function detectDeviceType() {
  if (/Mobi|Android/i.test(navigator.userAgent)) return 2
  return 1
}

export function describeWebAuthnError(error: unknown): string {
  if (!(error instanceof Error)) return 'Passkey operation failed'
  const message = error.message || ''
  const name = 'name' in error ? String((error as DOMException).name) : ''
  if (
    name === 'SecurityError' ||
    /operation is insecure/i.test(message) ||
    /publickeycredential/i.test(message)
  ) {
    if (!window.isSecureContext) {
      return 'Passkeys require HTTPS (or localhost). Open Genesis Drop over https:// and try again.'
    }
    return `Passkeys failed in this browser context (${window.location.host}). Make sure you are on HTTPS and retry — the server should now match this domain automatically.`
  }
  if (name === 'NotAllowedError') {
    return 'Passkey prompt was cancelled or timed out.'
  }
  return message || 'Passkey operation failed'
}

export async function createPasskey(publicKey: Record<string, unknown>) {
  try {
    const credential = (await navigator.credentials.create({
      publicKey: normalizeCreationOptions(publicKey),
    })) as PublicKeyCredential | null
    if (!credential) throw new Error('Passkey creation was cancelled')
    const response = credential.response as AuthenticatorAttestationResponse
    return {
      id: credential.id,
      rawId: bufferToBase64Url(credential.rawId),
      type: credential.type,
      response: {
        clientDataJSON: bufferToBase64Url(response.clientDataJSON),
        attestationObject: bufferToBase64Url(response.attestationObject),
      },
    }
  } catch (error) {
    throw new Error(describeWebAuthnError(error))
  }
}

export async function assertPasskey(publicKey: Record<string, unknown>) {
  try {
    const credential = (await navigator.credentials.get({
      publicKey: normalizeRequestOptions(publicKey),
    })) as PublicKeyCredential | null
    if (!credential) throw new Error('Passkey sign-in was cancelled')
    const response = credential.response as AuthenticatorAssertionResponse
    return {
      id: credential.id,
      rawId: bufferToBase64Url(credential.rawId),
      type: credential.type,
      response: {
        clientDataJSON: bufferToBase64Url(response.clientDataJSON),
        authenticatorData: bufferToBase64Url(response.authenticatorData),
        signature: bufferToBase64Url(response.signature),
        userHandle: response.userHandle ? bufferToBase64Url(response.userHandle) : undefined,
      },
    }
  } catch (error) {
    throw new Error(describeWebAuthnError(error))
  }
}
