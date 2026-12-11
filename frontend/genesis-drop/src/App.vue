<script setup lang="ts">
import { watch } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'

import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

// Session state can change outside navigation (device revoked elsewhere, token
// renewal failed): move to the screen that matches it.
watch(
  () => [auth.isAuthenticated, auth.needsDevice] as const,
  ([authenticated, needsDevice]) => {
    if (!auth.bootstrapped) return
    if (!authenticated && (route.meta.requiresAuth || route.meta.requiresDevice)) {
      void router.replace({ name: 'login' })
    } else if (authenticated && needsDevice && route.meta.requiresDevice) {
      void router.replace({ name: 'setup-device', query: { redirect: route.fullPath } })
    }
  },
)
</script>

<template>
  <RouterView />
</template>
