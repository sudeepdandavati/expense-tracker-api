import {
  useCallback,
  useEffect,
  useMemo,
  useState,
} from 'react'

import AuthContext from './AuthContext.js'
import authService from '../services/authService'

function AuthProvider({ children }) {
  const [user, setUser] = useState(null)
  const [loading, setLoading] = useState(true)

  const logout = useCallback(() => {
    authService.logout()
    setUser(null)
  }, [])

  const login = useCallback(async (credentials) => {
    await authService.login(credentials)

    try {
      const currentUser = await authService.getCurrentUser()
      setUser(currentUser)
      return currentUser
    } catch (error) {
      authService.logout()
      setUser(null)
      throw error
    }
  }, [])

  const register = useCallback(async (userData) => {
    return authService.register(userData)
  }, [])

  useEffect(() => {
    let active = true

    async function restoreSession() {
      if (!authService.isAuthenticated()) {
        if (active) {
          setLoading(false)
        }
        return
      }

      try {
        const currentUser = await authService.getCurrentUser()

        if (active) {
          setUser(currentUser)
        }
      } catch {
        authService.logout()

        if (active) {
          setUser(null)
        }
      } finally {
        if (active) {
          setLoading(false)
        }
      }
    }

    restoreSession()

    return () => {
      active = false
    }
  }, [])

  const value = useMemo(
    () => ({
      user,
      loading,
      isAuthenticated: Boolean(user),
      login,
      register,
      logout,
    }),
    [user, loading, login, register, logout],
  )

  return (
    <AuthContext.Provider value={value}>
      {children}
    </AuthContext.Provider>
  )
}

export default AuthProvider