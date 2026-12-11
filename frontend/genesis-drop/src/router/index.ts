import { createRouter, createWebHistory, type RouteLocationRaw } from 'vue-router'

import { useAuthStore } from '@/stores/auth'

declare module 'vue-router' {
  interface RouteMeta {
    /** Only for signed-out visitors. */
    guest?: boolean
    requiresAuth?: boolean
    /** Signed in AND this browser is one of the user's devices. */
    requiresDevice?: boolean
  }
}

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/LoginView.vue'),
      meta: { guest: true },
    },
    {
      path: '/setup-passkey',
      name: 'setup-device',
      component: () => import('../views/PasskeySetupView.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/',
      name: 'home',
      component: () => import('../views/HomeView.vue'),
      meta: { requiresAuth: true, requiresDevice: true },
    },
    {
      // Opened by scanning the QR code shown on a new browser.
      path: '/approve',
      name: 'approve',
      component: () => import('../views/ApproveDeviceView.vue'),
      meta: { requiresAuth: true, requiresDevice: true },
    },
    {
      path: '/settings/security',
      name: 'security',
      component: () => import('../views/SecuritySettingsView.vue'),
      meta: { requiresAuth: true, requiresDevice: true },
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

function safeRedirect(value: unknown): string | null {
  return typeof value === 'string' && value.startsWith('/') && !value.startsWith('//') ? value : null
}

router.beforeEach(async (to): Promise<boolean | RouteLocationRaw> => {
  const auth = useAuthStore()
  if (!auth.bootstrapped) {
    await auth.bootstrap()
  }
  if ((to.meta.requiresAuth || to.meta.requiresDevice) && !auth.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.meta.guest && auth.isAuthenticated) {
    return auth.needsDevice
      ? { name: 'setup-device', query: to.query.redirect ? { redirect: to.query.redirect } : {} }
      : (safeRedirect(to.query.redirect) ?? { name: 'home' })
  }
  if (to.meta.requiresDevice && auth.needsDevice) {
    return { name: 'setup-device', query: { redirect: to.fullPath } }
  }
  if (to.name === 'setup-device' && auth.isAuthenticated && !auth.needsDevice) {
    return safeRedirect(to.query.redirect) ?? { name: 'home' }
  }
  return true
})

export default router
