import api, { TOKEN_STORAGE_KEY } from './api'

const authService = {
  async register(userData) {
    const response = await api.post('/auth/register', userData)
    return response.data
  },

  async login(credentials) {
    const response = await api.post('/auth/login', credentials)
    const authData = response.data

    if (!authData.accessToken) {
      throw new Error('Login response did not contain an access token.')
    }

    window.sessionStorage.setItem(
      TOKEN_STORAGE_KEY,
      authData.accessToken
    )

    return authData
  },

  async getCurrentUser() {
    const response = await api.get('/auth/me')
    return response.data
  },

  logout() {
    window.sessionStorage.removeItem(TOKEN_STORAGE_KEY)
  },

  isAuthenticated() {
    return Boolean(
      window.sessionStorage.getItem(TOKEN_STORAGE_KEY)
    )
  },
}

export default authService