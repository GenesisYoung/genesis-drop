/**
 * Typed WebAuthn helpers. The server sends options as JSON (binary fields base64url);
 * browsers that support `PublicKeyCredential.parseCreationOptionsFromJSON` /
 * `parseRequestOptionsFromJSON` decode them natively, others use the fallback below.
 */
import { base64UrlToBytes, bytesToBase64Url } from './base64url'

export type CreationOptionsJSON = PublicKeyCredentialCreationOptionsJSON
export type RequestOptionsJSON = PublicKeyCredentialRequestOptionsJSON

export interface RegistrationCredentialJSON {
  id: string
  rawId: string
  type: string
  authenticatorAttachment?: string | null
  response: {
    clientDataJSON: string
    attestationObject: string
    transports?: string[]
  }
}

export interface AssertionCredentialJSON {
  id: string
  rawId: string
  type: string
  response: {
    clientDataJSON: string
    authenticatorData: string
    signature: string
    userHandle?: string
  }
}

type DescriptorJSON = PublicKeyCredentialDescriptorJSON

function descriptor(d: DescriptorJSON): PublicKeyCredentialDescriptor {
  // Transports are deliberately not forwarded: restricting them can hide the
  // QR-code (hybrid) and password-manager options from the browser's prompt.
  return { type: 'public-key', id: base64UrlToBytes(d.id) }
}

export function decodeCreationOptions(json: CreationOptionsJSON): PublicKeyCredentialCreationOptions {
  const native = typeof PublicKeyCredential !== 'undefined' ? PublicKeyCredential.parseCreationOptionsFromJSON : undefined
  if (typeof native === 'function') {
    try {
      return native.call(PublicKeyCredential, json)
    } catch {
      /* fall back to the manual decoder */
    }
  }
  const { challenge, user, excludeCredentials, ...rest } = json
  return {
    ...(rest as Omit<PublicKeyCredentialCreationOptions, 'challenge' | 'user' | 'excludeCredentials'>),
    challenge: base64UrlToBytes(challenge),
    user: { ...user, id: base64UrlToBytes(user.id) },
    excludeCredentials: (excludeCredentials ?? []).map(descriptor),
  }
}

export function decodeRequestOptions(json: RequestOptionsJSON): PublicKeyCredentialRequestOptions {
  const native = typeof PublicKeyCredential !== 'undefined' ? PublicKeyCredential.parseRequestOptionsFromJSON : undefined
  if (typeof native === 'function') {
    try {
      return native.call(PublicKeyCredential, json)
    } catch {
      /* fall back to the manual decoder */
    }
  }
  const { challenge, allowCredentials, ...rest } = json
  return {
    ...(rest as Omit<PublicKeyCredentialRequestOptions, 'challenge' | 'allowCredentials'>),
    challenge: base64UrlToBytes(challenge),
    allowCredentials: (allowCredentials ?? []).map(descriptor),
  }
}

export function detectDeviceName() {
  const ua = navigator.userAgent
  const browser = /Edg\//.test(ua)
    ? 'Edge'
    : /Firefox\//.test(ua)
      ? 'Firefox'
      : /Chrome\//.test(ua)
        ? 'Chrome'
        : /Safari\//.test(ua)
          ? 'Safari'
          : 'Browser'
  if (/iPhone|iPad/.test(ua)) return `iOS ${browser}`
  if (/Android/.test(ua)) return `Android ${browser}`
  if (/CrOS/.test(ua)) return `ChromeOS ${browser}`
  if (/Mac/.test(ua)) return `Mac ${browser}`
  if (/Windows/.test(ua)) return `Windows ${browser}`
  if (/Linux/.test(ua)) return `Linux ${browser}`
  return `Web ${browser}`
}

export function detectDeviceType() {
  if (/Mobi|Android|iPhone|iPad/i.test(navigator.userAgent)) return 2
  return 1
}

export const NO_AUTHENTICATOR_HINT =
  'No passkey provider answered. On Linux there is no built-in authenticator: choose "Use a phone or tablet" to scan a QR code, use a security key, or use a password manager (Google Password Manager in Chrome, Bitwarden, 1Password, Proton Pass). You can also approve this browser from a device you are already signed in on.'

export function describeWebAuthnError(error: unknown): string {
  if (!(error instanceof Error)) return 'Passkey operation failed'
  const message = error.message || ''
  const name = error.name || ''
  if (typeof window !== 'undefined' && !window.isSecureContext) {
    return 'Passkeys require HTTPS (or localhost). Open Genesis Drop over https:// and try again.'
  }
  if (typeof PublicKeyCredential === 'undefined') {
    return 'This browser does not support passkeys. Use a current Chrome, Edge, Firefox or Safari, or approve this browser from another device.'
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
    return (
      'The passkey prompt was cancelled or timed out. If no prompt appeared, this browser may have no passkey provider. ' +
      NO_AUTHENTICATOR_HINT
    )
  }
  if (name === 'AbortError') {
    return 'The passkey prompt was closed.'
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

export async function createPasskey(options: CreationOptionsJSON): Promise<RegistrationCredentialJSON> {
  let credential: PublicKeyCredential | null
  try {
    credential = (await navigator.credentials.create({
      publicKey: decodeCreationOptions(options),
    })) as PublicKeyCredential | null
  } catch (error) {
    throw new Error(describeWebAuthnError(error))
  }
  if (!credential) throw new Error('Passkey creation was cancelled')
  const response = credential.response as AuthenticatorAttestationResponse
  return {
    id: credential.id,
    rawId: bytesToBase64Url(credential.rawId),
    type: credential.type,
    authenticatorAttachment: credential.authenticatorAttachment,
    response: {
      clientDataJSON: bytesToBase64Url(response.clientDataJSON),
      attestationObject: bytesToBase64Url(response.attestationObject),
      transports: typeof response.getTransports === 'function' ? response.getTransports() : undefined,
    },
  }
}

export async function assertPasskey(options: RequestOptionsJSON): Promise<AssertionCredentialJSON> {
  let credential: PublicKeyCredential | null
  try {
    credential = (await navigator.credentials.get({
      publicKey: decodeRequestOptions(options),
    })) as PublicKeyCredential | null
  } catch (error) {
    throw new Error(describeWebAuthnError(error))
  }
  if (!credential) throw new Error('Passkey sign-in was cancelled')
  const response = credential.response as AuthenticatorAssertionResponse
  return {
    id: credential.id,
    rawId: bytesToBase64Url(credential.rawId),
    type: credential.type,
    response: {
      clientDataJSON: bytesToBase64Url(response.clientDataJSON),
      authenticatorData: bytesToBase64Url(response.authenticatorData),
      signature: bytesToBase64Url(response.signature),
      userHandle: response.userHandle ? bytesToBase64Url(response.userHandle) : undefined,
    },
  }
}
