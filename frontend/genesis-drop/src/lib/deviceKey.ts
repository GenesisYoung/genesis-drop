/**
 * The browser's device key: an ECDSA P-256 key pair created with WebCrypto.
 *
 * The private key is generated with `extractable: false`, so script running on the
 * page can use it to sign but can never read or export it; it is kept in IndexedDB
 * (structured clone keeps the CryptoKey handle, not the key bytes). Only the public
 * key (SPKI, base64url) is sent to the server. Each request that acts as this device
 * signs a fresh server challenge with it (see `deviceProofMessage`).
 *
 * If IndexedDB is unavailable (some private-browsing modes), the key lives in memory
 * and this browser has to be set up again after a reload.
 */
import { bytesToBase64Url } from './base64url'

export const DEVICE_PROOF_PREFIX = 'genesis-drop/device-proof/v1'
export const PAIRING_CLAIM_PREFIX = 'genesis-drop/pairing-claim/v1'
export const KEY_ALG = 'ES256'

/** What the server signs over for a device proof. Must match DeviceProofService. */
export function deviceProofMessage(deviceId: string, challenge: string): string {
  return `${DEVICE_PROOF_PREFIX}\n${deviceId}\n${challenge}`
}

/** What the new browser signs to claim an approved pairing. Must match PairingService. */
export function pairingClaimMessage(pairingId: string, pollToken: string): string {
  return `${PAIRING_CLAIM_PREFIX}\n${pairingId}\n${pollToken}`
}

export interface StoredDeviceKey {
  privateKey: CryptoKey
  /** SPKI public key, base64url. */
  publicKey: string
  /** Set once the server has bound this key to a device. */
  deviceId: string | null
  createdAt: string
}

export interface DeviceKeyRequest {
  publicKey: string
  keyAlg: string
  deviceName: string
  deviceType: number
}

const DB_NAME = 'genesis-drop'
const STORE = 'device-key'
const RECORD = 'current'

let memoryKey: StoredDeviceKey | null = null

function openDb(): Promise<IDBDatabase | null> {
  if (typeof indexedDB === 'undefined') return Promise.resolve(null)
  return new Promise((resolve) => {
    try {
      const request = indexedDB.open(DB_NAME, 1)
      request.onupgradeneeded = () => request.result.createObjectStore(STORE)
      request.onsuccess = () => resolve(request.result)
      request.onerror = () => resolve(null)
      request.onblocked = () => resolve(null)
    } catch {
      resolve(null)
    }
  })
}

async function withStore<T>(
  mode: IDBTransactionMode,
  run: (store: IDBObjectStore) => IDBRequest<T>,
): Promise<T | undefined> {
  const db = await openDb()
  if (!db) return undefined
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE, mode)
    const request = run(tx.objectStore(STORE))
    tx.oncomplete = () => {
      db.close()
      resolve(request.result)
    }
    tx.onerror = () => {
      db.close()
      reject(tx.error)
    }
  })
}

async function save(key: StoredDeviceKey | null): Promise<void> {
  memoryKey = key
  try {
    if (key) await withStore('readwrite', (store) => store.put(key, RECORD))
    else await withStore('readwrite', (store) => store.delete(RECORD))
  } catch {
    /* memory only */
  }
}

export async function loadDeviceKey(): Promise<StoredDeviceKey | null> {
  try {
    const stored = await withStore<StoredDeviceKey | undefined>('readonly', (store) => store.get(RECORD))
    if (stored) {
      memoryKey = stored
      return stored
    }
  } catch {
    /* fall back to memory */
  }
  return memoryKey
}

/** The existing key, or a new unbound one. */
export async function getOrCreateDeviceKey(): Promise<StoredDeviceKey> {
  const existing = await loadDeviceKey()
  if (existing) return existing
  const pair = await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, false, [
    'sign',
    'verify',
  ])
  const spki = await crypto.subtle.exportKey('spki', pair.publicKey)
  const created: StoredDeviceKey = {
    privateKey: pair.privateKey,
    publicKey: bytesToBase64Url(spki),
    deviceId: null,
    createdAt: new Date().toISOString(),
  }
  await save(created)
  return created
}

export async function markBound(deviceId: string): Promise<void> {
  const key = await loadDeviceKey()
  if (!key) throw new Error('No device key on this browser')
  await save({ ...key, deviceId })
}

/** Forget the key (sign-out of this device, or the server revoked it). */
export async function clearDeviceKey(): Promise<void> {
  await save(null)
}

/** WebCrypto signs ECDSA in IEEE P1363 (r || s) format, which the server verifies. */
export async function sign(message: string): Promise<string> {
  const key = await loadDeviceKey()
  if (!key) throw new Error('No device key on this browser')
  const signature = await crypto.subtle.sign(
    { name: 'ECDSA', hash: 'SHA-256' },
    key.privateKey,
    new TextEncoder().encode(message),
  )
  return bytesToBase64Url(signature)
}

export async function deviceKeyRequest(deviceName: string, deviceType: number): Promise<DeviceKeyRequest> {
  const key = await getOrCreateDeviceKey()
  return { publicKey: key.publicKey, keyAlg: KEY_ALG, deviceName, deviceType }
}
