import { errorMessage } from '@/lib/format'

/** Largest single file the server accepts. */
export const MAX_FILE_BYTES = 512 * 1024 * 1024

/**
 * Files in one send action. Each file is its own POST /api/transfers, so the
 * 512 MB per-file and per-request limits do not grow with the batch. Twenty
 * stays well under the device-proof challenge limit (120 per minute) and covers
 * a typical drop of documents or photos. Folder upload is not supported.
 */
export const MAX_BATCH_FILES = 20

export type FileSendStatus = 'ready' | 'sending' | 'sent' | 'failed'

export interface QueuedFile {
  id: string
  name: string
  size: number
  file: File
  status: FileSendStatus
  error?: string
  deliveryMode?: string
}

export interface TransferResult {
  fileName: string
  deliveryMode: string
}

export interface SendOutcome {
  id: string
  fileName: string
  ok: boolean
  deliveryMode?: string
  error?: string
}

export interface DroppedItem {
  isDirectory?: boolean
  file: File | null
}

let sequence = 0

export function createQueuedFile(file: File): QueuedFile {
  sequence += 1
  return {
    id: `file-${sequence}`,
    name: file.name,
    size: file.size,
    file,
    status: 'ready',
  }
}

export function filesFromList(list: FileList | readonly File[] | null | undefined): File[] {
  if (!list) return []
  return Array.from(list)
}

/** Dropped folders are skipped. Their contents are not walked. */
export function filesFromDrop(
  items: readonly DroppedItem[],
  fallback: readonly File[],
): { files: File[]; folderCount: number } {
  if (items.length === 0) return { files: [...fallback], folderCount: 0 }
  const files: File[] = []
  let folderCount = 0
  for (const item of items) {
    if (item.isDirectory) {
      folderCount += 1
      continue
    }
    if (item.file) files.push(item.file)
  }
  if (files.length === 0 && folderCount === 0) return { files: [...fallback], folderCount: 0 }
  return { files, folderCount }
}

export function appendFiles(current: readonly QueuedFile[], incoming: readonly File[]): QueuedFile[] {
  return [...current, ...incoming.map((file) => createQueuedFile(file))]
}

export function removeFile(current: readonly QueuedFile[], id: string): QueuedFile[] {
  return current.filter((file) => file.id !== id)
}

export function totalBytes(files: readonly QueuedFile[]): number {
  return files.reduce((sum, file) => sum + file.size, 0)
}

/** Why the current selection cannot be sent, or null when it can. */
export function selectionError(files: readonly QueuedFile[]): string | null {
  if (files.length > MAX_BATCH_FILES) {
    const extra = files.length - MAX_BATCH_FILES
    return `You can send up to ${MAX_BATCH_FILES} files at a time. Remove ${extra} to continue.`
  }
  if (files.some((file) => file.size > MAX_FILE_BYTES)) return 'Files can be at most 512 MB.'
  return null
}

export function pendingSend(
  files: readonly QueuedFile[],
  mode: 'all-unsent' | 'failed-only',
): QueuedFile[] {
  if (mode === 'failed-only') return files.filter((file) => file.status === 'failed')
  return files.filter((file) => file.status !== 'sent')
}

export type SendUpdate = Partial<Pick<QueuedFile, 'status' | 'error' | 'deliveryMode'>>

/**
 * Uploads files one after another. A failure is recorded on that file and the
 * rest still run. More than {@link MAX_BATCH_FILES} throws before any upload.
 */
export async function sendQueued(
  files: readonly QueuedFile[],
  sendOne: (file: File) => Promise<TransferResult>,
  onUpdate: (id: string, patch: SendUpdate) => void,
): Promise<SendOutcome[]> {
  if (files.length > MAX_BATCH_FILES) {
    throw new Error(`You can send up to ${MAX_BATCH_FILES} files at a time.`)
  }
  const outcomes: SendOutcome[] = []
  for (const item of files) {
    if (item.status === 'sent') continue
    if (item.size > MAX_FILE_BYTES) {
      const error = 'Files can be at most 512 MB.'
      onUpdate(item.id, { status: 'failed', error })
      outcomes.push({ id: item.id, fileName: item.name, ok: false, error })
      continue
    }
    onUpdate(item.id, { status: 'sending', error: undefined })
    try {
      const result = await sendOne(item.file)
      onUpdate(item.id, { status: 'sent', deliveryMode: result.deliveryMode, error: undefined })
      outcomes.push({
        id: item.id,
        fileName: result.fileName,
        ok: true,
        deliveryMode: result.deliveryMode,
      })
    } catch (error) {
      const message = errorMessage(error, 'Transfer failed')
      onUpdate(item.id, { status: 'failed', error: message })
      outcomes.push({ id: item.id, fileName: item.name, ok: false, error: message })
    }
  }
  return outcomes
}

/** Status line after a send. One successful file keeps the original wording. */
export function describeSendResult(outcomes: readonly SendOutcome[]): string {
  const only = outcomes.length === 1 ? outcomes[0] : undefined
  if (only?.ok) {
    return only.deliveryMode === 'realtime'
      ? `Sent ${only.fileName} in real time`
      : `Stored ${only.fileName} until the other device comes online`
  }
  const sent = outcomes.filter((outcome) => outcome.ok)
  const failed = outcomes.length - sent.length
  if (failed === 0) {
    const staged = sent.filter((outcome) => outcome.deliveryMode !== 'realtime').length
    if (staged === 0) return `Sent ${sent.length} files`
    if (staged === sent.length) {
      return `Stored ${sent.length} files until the other device comes online`
    }
    return `Sent ${sent.length} files. ${staged} will wait on the server until the other device is online.`
  }
  return `Sent ${sent.length} of ${outcomes.length}. ${failed} failed.`
}
