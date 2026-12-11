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
  if (/CrOS/.test(ua)) return 'ChromeOS Browser'
  if (/Linux/.test(ua)) return 'Linux Browser'
  return 'Web Browser'
}

export function detectDeviceType() {
  if (/Mobi|Android/i.test(navigator.userAgent)) return 2
  return 1
}

const NO_AUTHENTICATOR_HINT =
  'No passkey provider answered. On Linux there is no built-in authenticator: choose "Use a phone or tablet" to scan a QR code, use a security key, or use a password manager (Google Password Manager in Chrome, Bitwarden, 1Password, Proton Pass). You can also approve this browser from a device you are already signed in on.'

export function describeWebAuthnError(error: unknown): string {
  if (!(error instanceof Error)) return 'Passkey operation failed'
  const message = error.message || ''
  const name = 'name' in error ? String((error as DOMException).name) : ''
  if (typeof window !== 'undefined' && !window.isSecureContext) {
    return 'Passkeys require HTTPS (or localhost). Open Genesis Drop over https:// and try again.'
  }
  if (name === 'SecurityError' || /operation is insecure/i.test(message)) {
    return `This page's address (${window.location.host}) is not allowed to use passkeys for Genesis Drop. Open the official address and retry.`
  }
  if (name === 'NotSupportedError' || /not supported|no available authenticator|no authenticator/i.test(message)) {
    return NO_AUTHENTICATOR_HINT
  }
  if (name === 'InvalidStateError') {
    return 'This passkey provider already holds a passkey for your account. Use "Use an existing passkey" instead, or pick a different provider.'
  }
  if (name === 'NotAllowedError') {
    return 'The passkey prompt was cancelled or timed out. If no prompt appeared, this browser may have no passkey provider. ' + NO_AUTHENTICATOR_HINT
  }
  if (name === 'AbortError') {
    return 'The passkey prompt was closed.'
  }
  if (typeof PublicKeyCredential === 'undefined') {
    return 'This browser does not support passkeys. Use a current Chrome, Edge, Firefox or Safari.'
  }
  return message || 'Passkey operation failed'
}

/** True when the OS has a built-in authenticator (Touch ID, Windows Hello, Android/iOS). False on most Linux desktops. */
export async function hasPlatformAuthenticator(): Promise<boolean> {
  try {
    if (typeof PublicKeyCredential === 'undefined') return false
    return await PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable()
  } catch {
    return false
  }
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
