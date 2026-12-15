import { describe, expect, it } from 'vitest'

import { createLiveReceiveQueue, type LiveMeta } from '../liveReceive'

function meta(transferId: number, fileName: string, fileSize: number): LiveMeta {
  return { transferId, fileName, fileSize }
}

describe('live receive ordering', () => {
  it('keeps each name when two metadata messages arrive before either file', () => {
    const queue = createLiveReceiveQueue()
    queue.push(meta(1, 'first.txt', 5))
    queue.push(meta(2, 'second.txt', 8))

    expect(queue.take(5)?.fileName).toBe('first.txt')
    expect(queue.take(8)?.fileName).toBe('second.txt')
    expect(queue.pending).toBe(0)
  })

  it('pairs a frame with the metadata of the same size when deliveries overlap', () => {
    const queue = createLiveReceiveQueue()
    queue.push(meta(1, 'first.txt', 5))
    queue.push(meta(2, 'second.txt', 8))

    expect(queue.take(8)?.fileName).toBe('second.txt')
    expect(queue.take(5)?.fileName).toBe('first.txt')
  })

  it('keeps send order when two live files are the same size', () => {
    const queue = createLiveReceiveQueue()
    queue.push(meta(1, 'a.txt', 4))
    queue.push(meta(2, 'b.txt', 4))

    expect(queue.take(4)?.fileName).toBe('a.txt')
    expect(queue.take(4)?.fileName).toBe('b.txt')
  })

  it('drops aborted metadata so the next file is not saved under that name', () => {
    const queue = createLiveReceiveQueue()
    queue.push(meta(1, 'lost.txt', 4))
    queue.push(meta(2, 'kept.txt', 4))
    queue.drop(1)

    expect(queue.take(4)?.fileName).toBe('kept.txt')
  })

  it('ignores a completion for a file whose bytes were already saved', () => {
    const queue = createLiveReceiveQueue()
    queue.push(meta(1, 'a.txt', 1))
    expect(queue.take(1)?.fileName).toBe('a.txt')
    queue.push(meta(2, 'b.txt', 1))
    queue.drop(1)

    expect(queue.take(1)?.fileName).toBe('b.txt')
  })

  it('reports a binary frame that has no metadata', () => {
    expect(createLiveReceiveQueue().take(3)).toBeNull()
  })
})
