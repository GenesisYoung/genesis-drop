import { createRouter, createWebHistory } from 'vue-router'

import { useAuthStore } from '@/stores/auth'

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
      name: 'setup-passkey',
      component: () => import('../views/PasskeySetupView.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/',
      name: 'home',
      component: () => import('../views/HomeView.vue'),
      meta: { requiresAuth: true, requiresPasskey: true },
    },
  ],
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (!auth.bootstrapped) {
    await auth.bootstrap()
  }
  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.meta.guest && auth.isAuthenticated) {
    return auth.needsPasskey ? { name: 'setup-passkey' } : { name: 'home' }
  }
  if (to.meta.requiresPasskey && auth.needsPasskey) {
    return { name: 'setup-passkey' }
  }
  if (to.name === 'setup-passkey' && auth.isAuthenticated && !auth.needsPasskey) {
    return { name: 'home' }
  }
  return true
})

export default router
