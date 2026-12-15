import { describe, expect, it } from 'vitest'

import {
  MAX_BATCH_FILES,
  MAX_FILE_BYTES,
  appendFiles,
  createQueuedFile,
  describeSendResult,
  filesFromDrop,
  filesFromList,
  pendingSend,
  removeFile,
  selectionError,
  sendQueued,
  totalBytes,
  type QueuedFile,
} from '../batchTransfer'

function file(name: string, contents = 'x'): File {
  return new File([contents], name, { type: 'text/plain' })
}

function queued(name: string, contents = 'x'): QueuedFile {
  return createQueuedFile(file(name, contents))
}

describe('multi-file selection', () => {
  it('keeps every file from the picker, with each size and the total', () => {
    const chosen = filesFromList([file('a.txt', 'a'), file('b.txt', 'bb'), file('c.txt', 'ccc')])
    const queuedFiles = appendFiles([], chosen)

    expect(queuedFiles.map((item) => item.name)).toEqual(['a.txt', 'b.txt', 'c.txt'])
    expect(queuedFiles.map((item) => item.size)).toEqual([1, 2, 3])
    expect(totalBytes(queuedFiles)).toBe(6)
  })

  it('adds dropped files and skips folders instead of uploading them', () => {
    const dropped = filesFromDrop(
      [
        { file: file('notes.txt', 'hi') },
        { isDirectory: true, file: null },
        { file: file('photo.bin', 'xyz') },
      ],
      [],
    )

    expect(dropped.folderCount).toBe(1)
    expect(dropped.files.map((item) => item.name)).toEqual(['notes.txt', 'photo.bin'])
  })

  it('removes one file without dropping the others', () => {
    const queuedFiles = appendFiles([], [file('a.txt'), file('b.txt'), file('c.txt')])
    const removed = queuedFiles[1]
    expect(removed).toBeDefined()
    const rest = removeFile(queuedFiles, removed!.id)
    expect(rest.map((item) => item.name)).toEqual(['a.txt', 'c.txt'])
  })

  it('blocks a selection over the batch limit or over 512 MB per file', () => {
    const tooMany = Array.from({ length: MAX_BATCH_FILES + 1 }, (_, index) =>
      createQueuedFile(file(`${index}.txt`)),
    )
    expect(selectionError(tooMany)).toBe(
      `You can send up to ${MAX_BATCH_FILES} files at a time. Remove 1 to continue.`,
    )
    expect(selectionError(tooMany.slice(0, MAX_BATCH_FILES))).toBeNull()

    const oversized = createQueuedFile(file('big.bin'))
    oversized.size = MAX_FILE_BYTES + 1
    expect(selectionError([createQueuedFile(file('ok.txt')), oversized])).toBe(
      'Files can be at most 512 MB.',
    )
  })
})

describe('sequential send', () => {
  it('sends every file when one fails, then a retry sends only the failed file', async () => {
    const files = [queued('a.txt', 'a'), queued('b.txt', 'b'), queued('c.txt', 'c')]
    const calls: string[] = []

    const first = await sendQueued(
      files,
      async (item) => {
        calls.push(item.name)
        if (item.name === 'b.txt') throw new Error('disk full')
        return { fileName: item.name, deliveryMode: 'realtime' }
      },
      (id, patch) => {
        const item = files.find((candidate) => candidate.id === id)
        if (!item || !patch.status) return
        item.status = patch.status
        item.error = patch.error
        item.deliveryMode = patch.deliveryMode
      },
    )

    expect(calls).toEqual(['a.txt', 'b.txt', 'c.txt'])
    expect(first.map((outcome) => outcome.ok)).toEqual([true, false, true])
    expect(first.find((outcome) => !outcome.ok)?.error).toBe('disk full')
    expect(describeSendResult(first)).toBe('Sent 2 of 3. 1 failed.')
    expect(files.find((item) => item.name === 'b.txt')?.status).toBe('failed')

    calls.length = 0
    const retry = await sendQueued(
      pendingSend(files, 'failed-only'),
      async (item) => {
        calls.push(item.name)
        return { fileName: item.name, deliveryMode: 'staged' }
      },
      () => {},
    )

    expect(calls).toEqual(['b.txt'])
    expect(describeSendResult(retry)).toBe('Stored b.txt until the other device comes online')
  })

  it('keeps the single-file status text', () => {
    expect(
      describeSendResult([
        { id: '1', fileName: 'notes.txt', ok: true, deliveryMode: 'realtime' },
      ]),
    ).toBe('Sent notes.txt in real time')
    expect(
      describeSendResult([{ id: '1', fileName: 'notes.txt', ok: true, deliveryMode: 'staged' }]),
    ).toBe('Stored notes.txt until the other device comes online')
  })

  it('does not start a send that is over the batch limit', async () => {
    const files = Array.from({ length: MAX_BATCH_FILES + 1 }, (_, index) => queued(`${index}.txt`))
    let calls = 0
    await expect(
      sendQueued(
        files,
        async () => {
          calls += 1
          return { fileName: 'x', deliveryMode: 'realtime' }
        },
        () => {},
      ),
    ).rejects.toThrow(`You can send up to ${MAX_BATCH_FILES} files at a time.`)
    expect(calls).toBe(0)
  })
})
