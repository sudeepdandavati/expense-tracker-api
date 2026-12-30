
import api from './api'

const dashboardService = {
  async getDashboard(params = {}, config = {}) {
    const response = await api.get('/dashboard', {
      ...config,
      params,
    })

    return response.data
  },
}

export default dashboardService
