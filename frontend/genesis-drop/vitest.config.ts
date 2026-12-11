import { fileURLToPath, URL } from 'node:url'

import { defineConfig } from 'vitest/config'

export default defineConfig({
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  test: {
    // The tested modules use WebCrypto, atob/btoa and TextEncoder, which Node provides.
    environment: 'node',
    include: ['src/**/__tests__/*.spec.ts'],
  },
})
