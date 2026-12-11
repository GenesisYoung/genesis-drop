import { describe, expect, it } from 'vitest'

import { base64UrlToBytes, bytesToBase64Url } from '../base64url'

describe('base64url', () => {
  it('round-trips arbitrary bytes without padding or +/ characters', () => {
    const bytes = new Uint8Array(256).map((_, i) => i)
    const encoded = bytesToBase64Url(bytes)
    expect(encoded).not.toMatch(/[+/=]/)
    expect(Array.from(base64UrlToBytes(encoded))).toEqual(Array.from(bytes))
  })

  it('handles every padding length', () => {
    for (const length of [0, 1, 2, 3, 4, 5]) {
      const bytes = new Uint8Array(length).fill(0xfb)
      expect(Array.from(base64UrlToBytes(bytesToBase64Url(bytes)))).toEqual(Array.from(bytes))
    }
  })

  it('encodes views over a larger buffer correctly', () => {
    const buffer = new Uint8Array([9, 1, 2, 3, 9])
    expect(bytesToBase64Url(buffer.subarray(1, 4))).toBe(bytesToBase64Url(new Uint8Array([1, 2, 3])))
  })
})
