<script setup lang="ts">
import { ref } from 'vue'

import { saveBlob } from '@/api/client'

/** Shows freshly generated recovery codes once, with copy and download. */
const props = defineProps<{ codes: string[]; username: string }>()
defineEmits<{ close: [] }>()

const copied = ref(false)

function asText() {
  return [
    `Genesis Drop recovery codes for ${props.username}`,
    `Generated ${new Date().toLocaleString()}`,
    'Each code works once. Keep them somewhere safe and offline.',
    '',
    ...props.codes,
    '',
  ].join('\n')
}

async function copy() {
  await navigator.clipboard.writeText(asText())
  copied.value = true
}

function download() {
  saveBlob(new Blob([asText()], { type: 'text/plain' }), 'genesis-drop-recovery-codes.txt')
}
</script>

<template>
  <div class="codes-box" role="region" aria-label="Recovery codes">
    <p>
      <strong>Save these codes now.</strong> They are shown only once. Each one lets you set up a new
      device with your password if you lose access to all your devices and passkeys.
    </p>
    <ol class="codes">
      <li v-for="code in codes" :key="code"><code>{{ code }}</code></li>
    </ol>
    <div class="actions">
      <button class="btn secondary" type="button" @click="copy">{{ copied ? 'Copied' : 'Copy' }}</button>
      <button class="btn secondary" type="button" @click="download">Download .txt</button>
      <button class="btn" type="button" @click="$emit('close')">I saved them</button>
    </div>
  </div>
</template>

<style scoped>
.codes-box {
  display: grid;
  gap: 0.8rem;
  padding: 1rem;
  border-radius: 12px;
  border: 1px dashed var(--ember);
  background: rgba(196, 92, 38, 0.06);
}

.codes {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(9rem, 1fr));
  gap: 0.4rem 1rem;
  padding-left: 1.4rem;
}

code {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 1rem;
  letter-spacing: 0.05em;
}

.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
}
</style>
