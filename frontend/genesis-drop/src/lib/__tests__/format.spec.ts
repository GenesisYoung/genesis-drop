import { describe, expect, it } from 'vitest'

import { formatBytes, normalizeCode } from '../format'

describe('format helpers', () => {
  it('normalizes typed codes like the server', () => {
    expect(normalizeCode(' abcd-ef12 ')).toBe('ABCDEF12')
    expect(normalizeCode('abcd ef12')).toBe('ABCDEF12')
  })

  it('formats sizes', () => {
    expect(formatBytes(512)).toBe('512 B')
    expect(formatBytes(2048)).toBe('2.0 KB')
    expect(formatBytes(512 * 1024 * 1024)).toBe('512.0 MB')
  })
})
