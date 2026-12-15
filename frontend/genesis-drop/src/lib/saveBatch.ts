import { errorMessage } from '@/lib/format'

export interface SaveItem {
  name: string
  load: () => Promise<Blob>
}

export interface SaveFailure {
  name: string
  error: string
  /** Set when the bytes were loaded but writing them failed, so the caller can keep them. */
  blob?: Blob
}

export class SaveCancelled extends Error {
  constructor() {
    super('Save cancelled')
    this.name = 'SaveCancelled'
  }
}

export function isSaveCancelled(error: unknown): boolean {
  return (
    error instanceof SaveCancelled || (error instanceof DOMException && error.name === 'AbortError')
  )
}

/** One path segment, so a stored name cannot climb out of the folder the user picked. */
export function sanitizeFileName(name: string): string {
  const base = name.split(/[/\\]/).pop() ?? ''
  const cleaned = base.replace(/[\u0000-\u001f]/g, '').trim()
  if (!cleaned || cleaned === '.' || cleaned === '..') return 'file'
  return cleaned
}

export function uniqueFileName(name: string, used: Set<string>): string {
  const safe = sanitizeFileName(name)
  const key = safe.toLowerCase()
  if (!used.has(key)) {
    used.add(key)
    return safe
  }
  const dot = safe.lastIndexOf('.')
  const stem = dot > 0 ? safe.slice(0, dot) : safe
  const ext = dot > 0 ? safe.slice(dot) : ''
  let n = 2
  let candidate = `${stem} (${n})${ext}`
  while (used.has(candidate.toLowerCase())) {
    n += 1
    candidate = `${stem} (${n})${ext}`
  }
  used.add(candidate.toLowerCase())
  return candidate
}

/**
 * Saves files one at a time. One failure does not skip the rest.
 * Names are made unique so two files called "notes.txt" do not overwrite each other.
 */
export async function saveAll(
  items: readonly SaveItem[],
  write: (name: string, blob: Blob) => Promise<void>,
  onProgress?: (index: number, total: number, name: string) => void,
): Promise<{ saved: number; failed: SaveFailure[] }> {
  const used = new Set<string>()
  let saved = 0
  const failed: SaveFailure[] = []
  for (let index = 0; index < items.length; index += 1) {
    const item = items[index]
    if (!item) continue
    const name = uniqueFileName(item.name, used)
    onProgress?.(index, items.length, name)
    let blob: Blob
    try {
      blob = await item.load()
    } catch (error) {
      failed.push({ name: item.name, error: errorMessage(error, 'Could not download the file') })
      continue
    }
    try {
      await write(name, blob)
      saved += 1
    } catch (error) {
      failed.push({ name, error: errorMessage(error, 'Could not save the file'), blob })
    }
  }
  return { saved, failed }
}

export function describeSaveResult(
  action: 'Downloaded' | 'Saved',
  saved: number,
  failed: number,
): string {
  const total = saved + failed
  if (failed === 0) return saved === 1 ? `${action} 1 file` : `${action} ${saved} files`
  if (saved === 0) return failed === 1 ? 'Could not save 1 file' : `Could not save ${failed} files`
  return `${action} ${saved} of ${total}. ${failed} failed.`
}

interface WritableStream {
  write(data: Blob): Promise<void>
  close(): Promise<void>
}

interface DirectoryHandle {
  getFileHandle(name: string, options: { create: boolean }): Promise<{
    createWritable(): Promise<WritableStream>
  }>
}

type DirectoryPicker = () => Promise<DirectoryHandle>

/**
 * Writes into a folder the user picks when the browser allows it (one gesture,
 * every file lands on disk). Otherwise uses the fallback, which is the normal
 * per-file browser download.
 */
export async function chooseWriter(
  fallback: (name: string, blob: Blob) => Promise<void>,
): Promise<(name: string, blob: Blob) => Promise<void>> {
  const host = globalThis as { showDirectoryPicker?: DirectoryPicker }
  if (typeof host.showDirectoryPicker !== 'function') return fallback
  let directory: DirectoryHandle
  try {
    directory = await host.showDirectoryPicker()
  } catch (error) {
    if (isSaveCancelled(error)) throw new SaveCancelled()
    return fallback
  }
  return async (name, blob) => {
    const handle = await directory.getFileHandle(name, { create: true })
    const stream = await handle.createWritable()
    await stream.write(blob)
    await stream.close()
  }
}

/** Triggers a browser download per file, with a short gap so they are not dropped as one click. */
export function anchorWriter(
  save: (blob: Blob, fileName: string) => void,
  gapMs = 300,
): (name: string, blob: Blob) => Promise<void> {
  return async (name, blob) => {
    save(blob, name)
    if (gapMs > 0) await new Promise((resolve) => setTimeout(resolve, gapMs))
  }
}
