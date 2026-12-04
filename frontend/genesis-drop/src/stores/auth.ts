import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { api, getToken, setToken } from '@/api/client'
import type { UserResponse } from '@/types/api'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<UserResponse | null>(null)
  const bootstrapped = ref(false)
  const error = ref<string | null>(null)

  const isAuthenticated = computed(() => !!user.value && !!getToken())

  async function bootstrap() {
    error.value = null
    const token = getToken()
    if (!token) {
      user.value = null
      bootstrapped.value = true
      return
    }
    try {
      user.value = await api.me()
    } catch {
      setToken(null)
      user.value = null
    } finally {
      bootstrapped.value = true
    }
  }

  async function login(username: string, password: string) {
    error.value = null
    const res = await api.login(username, password)
    setToken(res.accessToken)
    user.value = res.user
  }

  async function register(username: string, password: string) {
    error.value = null
    const res = await api.register(username, password)
    setToken(res.accessToken)
    user.value = res.user
  }

  function logout() {
    setToken(null)
    user.value = null
  }

  return { user, bootstrapped, error, isAuthenticated, bootstrap, login, register, logout }
})
