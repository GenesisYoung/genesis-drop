import { describe, expect, it } from 'vitest'

import {
  SaveCancelled,
  chooseWriter,
  describeSaveResult,
  sanitizeFileName,
  saveAll,
  uniqueFileName,
} from '../saveBatch'

describe('save all', () => {
  it('saves every file and continues after one failure', async () => {
    const written: string[] = []
    const result = await saveAll(
      [
        { name: 'a.txt', load: async () => new Blob(['a']) },
        { name: 'b.txt', load: async () => Promise.reject(new Error('missing')) },
        { name: 'c.txt', load: async () => new Blob(['ccc']) },
      ],
      async (name, blob) => {
        written.push(`${name}:${blob.size}`)
      },
    )

    expect(written).toEqual(['a.txt:1', 'c.txt:3'])
    expect(result.saved).toBe(2)
    expect(result.failed).toEqual([{ name: 'b.txt', error: 'missing' }])
    expect(describeSaveResult('Downloaded', result.saved, result.failed.length)).toBe(
      'Downloaded 2 of 3. 1 failed.',
    )
  })

  it('keeps the bytes when writing fails so they can be saved again', async () => {
    const result = await saveAll(
      [{ name: 'a.txt', load: async () => new Blob(['hello']) }],
      async () => {
        throw new Error('disk full')
      },
    )

    expect(result.saved).toBe(0)
    expect(result.failed[0]?.error).toBe('disk full')
    expect(result.failed[0]?.blob?.size).toBe(5)
  })

  it('sanitizes names and does not overwrite duplicates', () => {
    const used = new Set<string>()
    expect(sanitizeFileName('../notes.txt')).toBe('notes.txt')
    expect(sanitizeFileName('..')).toBe('file')
    expect(uniqueFileName('Notes.txt', used)).toBe('Notes.txt')
    expect(uniqueFileName('notes.txt', used)).toBe('notes (2).txt')
    expect(uniqueFileName('folder/photo.bin', used)).toBe('photo.bin')
  })

  it('writes into a picked folder, and treats cancelling the picker as a cancel', async () => {
    const host = globalThis as { showDirectoryPicker?: () => Promise<unknown> }
    const written: string[] = []
    host.showDirectoryPicker = async () => ({
      getFileHandle: async (name: string) => ({
        createWritable: async () => ({
          write: async (blob: Blob) => {
            written.push(`${name}:${blob.size}`)
          },
          close: async () => {},
        }),
      }),
    })

    const write = await chooseWriter(async () => {
      throw new Error('should use the folder')
    })
    await write('a.txt', new Blob(['hi']))
    expect(written).toEqual(['a.txt:2'])

    host.showDirectoryPicker = async () => {
      throw new DOMException('The user aborted a request.', 'AbortError')
    }
    await expect(chooseWriter(async () => {})).rejects.toBeInstanceOf(SaveCancelled)
    delete host.showDirectoryPicker
  })
})
