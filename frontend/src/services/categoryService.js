import api from './api'

const categoryService = {
  async getCategories(type) {
    const params = type ? { type } : {}
    const response = await api.get('/categories', { params })
    return response.data
  },

  async getCategory(id) {
    const response = await api.get(`/categories/${id}`)
    return response.data
  },

  async createCategory(categoryData) {
    const response = await api.post('/categories', categoryData)
    return response.data
  },

  async updateCategory(id, categoryData) {
    const response = await api.put(`/categories/${id}`, categoryData)
    return response.data
  },

  async deleteCategory(id) {
    await api.delete(`/categories/${id}`)
  },
}

export default categoryService