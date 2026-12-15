/** Metadata pushed ahead of a live file's binary WebSocket frame. */
export interface LiveMeta {
  transferId?: number
  incomingTransferId?: number
  fileName: string
  fileSize: number
  contentType?: string
  fromDeviceId?: string
}

export interface LiveReceiveQueue {
  push(meta: LiveMeta): void
  /** Pair the next binary frame with the metadata that describes those bytes. */
  take(byteLength: number): LiveMeta | null
  /** Drop metadata whose binary will not arrive (abort, or complete with no bytes). */
  drop(transferId: number | undefined): void
  dropHead(): void
  clear(): void
  readonly pending: number
}

function sameId(meta: LiveMeta, transferId: number): boolean {
  return Number(meta.transferId) === transferId || Number(meta.incomingTransferId) === transferId
}

function sameSize(meta: LiveMeta, byteLength: number): boolean {
  return Number(meta.fileSize) === byteLength
}

/**
 * Live files arrive as TRANSFER_META then one binary frame. A single metadata
 * slot keeps only the latest name, so two files queued back to back were saved
 * under the wrong name. This queue keeps every unmatched name and pairs a frame
 * with the oldest metadata of the same size (the oldest, when the sizes match).
 */
export function createLiveReceiveQueue(): LiveReceiveQueue {
  const pending: LiveMeta[] = []

  return {
    push(meta) {
      pending.push(meta)
    },
    take(byteLength) {
      if (pending.length === 0) return null
      const head = pending[0]
      if (!head) return null
      if (sameSize(head, byteLength) || pending.length === 1) {
        pending.shift()
        return head
      }
      const match = pending.findIndex((meta) => sameSize(meta, byteLength))
      if (match > 0) {
        const found = pending.splice(match, 1)[0]
        return found ?? null
      }
      pending.shift()
      return head
    },
    drop(transferId) {
      if (transferId == null || Number.isNaN(Number(transferId))) return
      const id = Number(transferId)
      const index = pending.findIndex((meta) => sameId(meta, id))
      if (index >= 0) pending.splice(index, 1)
    },
    dropHead() {
      pending.shift()
    },
    clear() {
      pending.length = 0
    },
    get pending() {
      return pending.length
    },
  }
}
