import { useCallback, useEffect, useMemo, useState } from 'react'
import {
  ArrowDownLeft,
  ArrowUpRight,
  FolderOpen,
  Pencil,
  Plus,
  RefreshCw,
  Search,
  Trash2,
  Wallet,
  X,
} from 'lucide-react'

import { useAuth } from '../../context/useAuth'
import categoryService from '../../services/categoryService'

const INITIAL_FORM = {
  name: '',
  type: 'EXPENSE',
  description: '',
}

function Categories() {
  const { user } = useAuth()

  const [categories, setCategories] = useState([])
  const [activeTab, setActiveTab] = useState('ALL')
  const [search, setSearch] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')

  const [modalOpen, setModalOpen] = useState(false)
  const [editingId, setEditingId] = useState(null)
  const [form, setForm] = useState(INITIAL_FORM)
  const [saving, setSaving] = useState(false)

  const [deletingId, setDeletingId] = useState(null)

  const loadCategories = useCallback(async () => {
    setLoading(true)
    setError('')

    try {
      const result = await categoryService.getCategories()
      setCategories(Array.isArray(result) ? result : [])
    } catch (err) {
      setError(
        err.response?.data?.message ||
        'Unable to load categories. Please try again.',
      )
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    const timer = setTimeout(() => {
      loadCategories()
    }, 0)

    return () => clearTimeout(timer)
  }, [loadCategories])

  const incomeCount = categories.filter(
    (category) => category.type === 'INCOME',
  ).length

  const expenseCount = categories.filter(
    (category) => category.type === 'EXPENSE',
  ).length

  const filteredCategories = useMemo(() => {
    return categories.filter((category) => {
      const matchesType =
        activeTab === 'ALL' || category.type === activeTab

      const query = search.trim().toLowerCase()

      const matchesSearch =
        !query ||
        category.name?.toLowerCase().includes(query) ||
        category.description?.toLowerCase().includes(query)

      return matchesType && matchesSearch
    })
  }, [categories, activeTab, search])

  function openCreateModal(type = 'EXPENSE') {
    setEditingId(null)
    setForm({ ...INITIAL_FORM, type })
    setError('')
    setSuccess('')
    setModalOpen(true)
  }

  function openEditModal(category) {
    setEditingId(category.id)
    setForm({
      name: category.name || '',
      type: category.type,
      description: category.description || '',
    })
    setError('')
    setSuccess('')
    setModalOpen(true)
  }

  function closeModal() {
    if (saving) return
    setModalOpen(false)
    setEditingId(null)
    setForm(INITIAL_FORM)
  }

  async function handleSubmit(event) {
    event.preventDefault()

    const name = form.name.trim()

    if (!name) {
      setError('Category name is required.')
      return
    }

    setSaving(true)
    setError('')
    setSuccess('')

    try {
      const payload = {
        name,
        type: form.type,
        description: form.description.trim() || null,
      }

      if (editingId !== null) {
        await categoryService.updateCategory(editingId, payload)
        setSuccess('Category updated successfully.')
      } else {
        await categoryService.createCategory(payload)
        setSuccess('Category created successfully.')
      }

      setModalOpen(false)
      setEditingId(null)
      setForm(INITIAL_FORM)

      await loadCategories()
    } catch (err) {
      setError(
        err.response?.data?.message ||
        'Unable to save category. Please try again.',
      )
    } finally {
      setSaving(false)
    }
  }

  async function handleDelete(category) {
    const confirmed = window.confirm(
      `Delete "${category.name}"? This action cannot be undone.`,
    )

    if (!confirmed) return

    setDeletingId(category.id)
    setError('')
    setSuccess('')

    try {
      await categoryService.deleteCategory(category.id)
      setSuccess(`${category.name} deleted successfully.`)
      await loadCategories()
    } catch (err) {
      setError(
        err.response?.data?.message ||
        'Unable to delete category. It may be used by existing transactions.',
      )
    } finally {
      setDeletingId(null)
    }
  }

  return (
    <main className="min-h-screen bg-slate-50">
      <header className="border-b border-slate-200 bg-white px-5 py-5 sm:px-8">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4">
          <div>
            <div className="flex items-center gap-2">
              <FolderOpen className="text-emerald-600" size={22} />
              <h1 className="text-xl font-bold text-slate-900">
                Categories
              </h1>
            </div>
            <p className="mt-1 text-sm text-slate-500">
              Manage your income and expense categories.
            </p>
          </div>

        </div>
      </header>

      <div className="mx-auto max-w-7xl space-y-6 p-5 sm:p-8">
        <section className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <p className="text-sm text-slate-500">
              Welcome, {user?.name || 'User'}
            </p>
            <h2 className="mt-1 text-2xl font-bold text-slate-900">
              Your categories
            </h2>
          </div>

          <button
            type="button"
            onClick={() => openCreateModal()}
            className="flex items-center gap-2 rounded-xl bg-emerald-600 px-4 py-3 text-sm font-semibold text-white shadow-sm hover:bg-emerald-700"
          >
            <Plus size={18} />
            Add category
          </button>
        </section>

        <section className="grid gap-4 sm:grid-cols-3">
          <SummaryCard
            label="Total categories"
            value={categories.length}
            icon={Wallet}
            color="blue"
          />
          <SummaryCard
            label="Income categories"
            value={incomeCount}
            icon={ArrowDownLeft}
            color="green"
          />
          <SummaryCard
            label="Expense categories"
            value={expenseCount}
            icon={ArrowUpRight}
            color="rose"
          />
        </section>

        {error && (
          <div role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-700">
            {error}
          </div>
        )}

        {success && (
          <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 p-4 text-sm text-emerald-700">
            {success}
          </div>
        )}

        <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-100 p-5">
            <div>
              <h3 className="font-semibold text-slate-900">
                Category list
              </h3>
              <p className="mt-1 text-xs text-slate-500">
                {filteredCategories.length} categories displayed
              </p>
            </div>

            <button
              type="button"
              onClick={loadCategories}
              disabled={loading}
              className="flex items-center gap-2 rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-600 hover:bg-slate-50 disabled:opacity-50"
            >
              <RefreshCw size={15} className={loading ? 'animate-spin' : ''} />
              Refresh
            </button>
          </div>

          <div className="flex flex-col gap-4 p-5 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex flex-wrap gap-2">
              {[
                { value: 'ALL', label: 'All categories' },
                { value: 'INCOME', label: 'Income' },
                { value: 'EXPENSE', label: 'Expenses' },
              ].map((tab) => (
                <button
                  key={tab.value}
                  type="button"
                  onClick={() => setActiveTab(tab.value)}
                  className={`rounded-lg px-4 py-2 text-sm font-medium ${
                    activeTab === tab.value
                      ? 'bg-emerald-600 text-white'
                      : 'bg-slate-100 text-slate-600 hover:bg-slate-200'
                  }`}
                >
                  {tab.label}
                </button>
              ))}
            </div>

            <div className="relative w-full sm:max-w-xs">
              <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" size={17} />
              <input
                type="search"
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                aria-label="Search categories"
                placeholder="Search categories..."
                className="w-full rounded-xl border border-slate-200 py-2.5 pl-10 pr-3 text-sm outline-none focus:border-emerald-500 focus:ring-2 focus:ring-emerald-100"
              />
            </div>
          </div>

          <div className="divide-y divide-slate-100">
            {loading ? (
              <div className="space-y-3 p-6">
                {[1, 2, 3].map((item) => (
                  <div key={item} className="h-16 animate-pulse rounded-xl bg-slate-100" />
                ))}
              </div>
            ) : filteredCategories.length === 0 ? (
              <div className="px-5 py-16 text-center">
                <FolderOpen className="mx-auto text-slate-300" size={40} />
                <h3 className="mt-4 font-semibold text-slate-800">
                  No categories found
                </h3>
                <p className="mt-2 text-sm text-slate-500">
                  Create a category or change your search.
                </p>
                <button
                  type="button"
                  onClick={() => openCreateModal(
                    activeTab === 'INCOME' ? 'INCOME' : 'EXPENSE',
                  )}
                  className="mt-5 rounded-xl bg-emerald-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-emerald-700"
                >
                  Create category
                </button>
              </div>
            ) : (
              filteredCategories.map((category) => (
                <article
                  key={category.id}
                  className="flex flex-wrap items-center justify-between gap-4 px-5 py-4 hover:bg-slate-50"
                >
                  <div className="flex min-w-0 items-center gap-4">
                    <div className={`rounded-xl p-3 ${
                      category.type === 'INCOME'
                        ? 'bg-emerald-100 text-emerald-700'
                        : 'bg-rose-100 text-rose-700'
                    }`}>
                      {category.type === 'INCOME'
                        ? <ArrowDownLeft size={20} />
                        : <ArrowUpRight size={20} />}
                    </div>

                    <div className="min-w-0">
                      <h4 className="truncate font-semibold text-slate-900">
                        {category.name}
                      </h4>
                      <p className="mt-1 truncate text-sm text-slate-500">
                        {category.description || 'No description'}
                      </p>
                    </div>
                  </div>

                  <div className="flex items-center gap-3">
                    <span className={`rounded-full px-3 py-1 text-xs font-semibold ${
                      category.type === 'INCOME'
                        ? 'bg-emerald-100 text-emerald-700'
                        : 'bg-rose-100 text-rose-700'
                    }`}>
                      {category.type}
                    </span>

                    <button
                      type="button"
                      title="Edit category"
                      onClick={() => openEditModal(category)}
                      className="rounded-lg p-2 text-slate-500 hover:bg-blue-50 hover:text-blue-600"
                    >
                      <Pencil size={17} />
                    </button>

                    <button
                      type="button"
                      title="Delete category"
                      disabled={deletingId === category.id}
                      onClick={() => handleDelete(category)}
                      className="rounded-lg p-2 text-slate-500 hover:bg-rose-50 hover:text-rose-600 disabled:opacity-40"
                    >
                      {deletingId === category.id
                        ? <RefreshCw size={17} className="animate-spin" />
                        : <Trash2 size={17} />}
                    </button>
                  </div>
                </article>
              ))
            )}
          </div>
        </section>
      </div>

      {modalOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-slate-950/50 p-4"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) closeModal()
          }}
        >
          <section
            role="dialog"
            aria-modal="true"
            aria-labelledby="category-modal-title"
            className="w-full max-w-lg rounded-2xl bg-white p-6 shadow-xl"
          >
            <div className="mb-6 flex items-center justify-between">
              <div>
                <h2 id="category-modal-title" className="text-xl font-bold text-slate-900">
                  {editingId !== null ? 'Edit category' : 'Create category'}
                </h2>
                <p className="mt-1 text-sm text-slate-500">
                  Enter your category information.
                </p>
              </div>

              <button
                type="button"
                aria-label="Close category form"
                onClick={closeModal}
                disabled={saving}
                className="rounded-lg p-2 text-slate-500 hover:bg-slate-100"
              >
                <X size={20} />
              </button>
            </div>

            <form onSubmit={handleSubmit} className="space-y-5">
              {error && (
                <div role="alert" className="rounded-lg bg-rose-50 p-3 text-sm text-rose-700">
                  {error}
                </div>
              )}

              <div>
                <label htmlFor="category-name" className="mb-2 block text-sm font-medium text-slate-700">
                  Category name *
                </label>
                <input
                  id="category-name"
                  required
                  maxLength={100}
                  value={form.name}
                  onChange={(event) => setForm({ ...form, name: event.target.value })}
                  placeholder="e.g. Groceries"
                  className="w-full rounded-xl border border-slate-200 px-4 py-3 text-sm outline-none focus:border-emerald-500 focus:ring-2 focus:ring-emerald-100"
                />
              </div>

              <div>
                <label htmlFor="category-type" className="mb-2 block text-sm font-medium text-slate-700">
                  Category type *
                </label>
                <select
                  id="category-type"
                  value={form.type}
                  onChange={(event) => setForm({ ...form, type: event.target.value })}
                  className="w-full rounded-xl border border-slate-200 bg-white px-4 py-3 text-sm outline-none focus:border-emerald-500"
                >
                  <option value="EXPENSE">Expense</option>
                  <option value="INCOME">Income</option>
                </select>
              </div>

              <div>
                <label htmlFor="category-description" className="mb-2 block text-sm font-medium text-slate-700">
                  Description
                </label>
                <textarea
                  id="category-description"
                  maxLength={255}
                  rows={3}
                  value={form.description}
                  onChange={(event) => setForm({ ...form, description: event.target.value })}
                  placeholder="Optional description..."
                  className="w-full resize-none rounded-xl border border-slate-200 px-4 py-3 text-sm outline-none focus:border-emerald-500"
                />
              </div>

              <div className="flex justify-end gap-3 border-t border-slate-100 pt-5">
                <button
                  type="button"
                  onClick={closeModal}
                  disabled={saving}
                  className="rounded-xl border border-slate-200 px-4 py-2.5 text-sm font-medium text-slate-600 hover:bg-slate-50"
                >
                  Cancel
                </button>

                <button
                  type="submit"
                  disabled={saving}
                  className="rounded-xl bg-emerald-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-emerald-700 disabled:opacity-50"
                >
                  {saving ? 'Saving...' : editingId !== null ? 'Save changes' : 'Create category'}
                </button>
              </div>
            </form>
          </section>
        </div>
      )}
    </main>
  )
}

function SummaryCard({ label, value, icon: Icon, color }) {
  const colors = {
    blue: 'bg-blue-100 text-blue-700',
    green: 'bg-emerald-100 text-emerald-700',
    rose: 'bg-rose-100 text-rose-700',
  }

  return (
    <article className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
      <div className="flex items-center justify-between">
        <p className="text-sm font-medium text-slate-500">{label}</p>
        <div className={`rounded-xl p-3 ${colors[color]}`}>
          <Icon size={20} />
        </div>
      </div>
      <p className="mt-5 text-3xl font-bold text-slate-900">{value}</p>
    </article>
  )
}

export default Categories
