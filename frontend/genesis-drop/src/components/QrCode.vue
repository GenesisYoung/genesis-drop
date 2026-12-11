<script setup lang="ts">
import { computed } from 'vue'
import { renderSVG } from 'uqr'

/** QR code rendered locally (no third-party service sees the code). */
const props = defineProps<{ value: string; label: string }>()

// renderSVG only emits <svg>/<path> built from the encoded bits; the value itself
// is never placed in the markup.
const svg = computed(() =>
  renderSVG(props.value, { ecc: 'M', border: 2, whiteColor: '#ffffff', blackColor: '#10231c' }),
)
</script>

<template>
  <!-- eslint-disable-next-line vue/no-v-html -->
  <div class="qr" role="img" :aria-label="label" v-html="svg"></div>
</template>

<style scoped>
.qr {
  width: min(240px, 70vw);
  aspect-ratio: 1;
  background: #fff;
  border-radius: 12px;
  padding: 0.4rem;
}

.qr :deep(svg) {
  width: 100%;
  height: 100%;
  display: block;
}
</style>
