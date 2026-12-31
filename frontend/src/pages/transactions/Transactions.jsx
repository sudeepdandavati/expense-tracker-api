import { useCallback, useEffect, useState } from 'react'
import {
  ArrowDownLeft,
  ArrowLeft,
  ArrowRight,
  ArrowUpRight,

  Edit2,
  Plus,
  RefreshCw,
  Search,
  Trash2,
  Wallet,
  X,
} from 'lucide-react'

import { useAuth } from '../../context/useAuth'
import transactionService from '../../services/transactionService'
import categoryService from '../../services/categoryService'
import { formatCurrency, formatDate } from '../../utils/formatCurrency'

const initialForm = {
  amount: '',
  type: 'EXPENSE',
  description: '',
  transactionDate: new Date().toLocaleDateString('en-CA'),
  categoryId: '',
}

function Transactions() {
  const { user } = useAuth()

  const [transactions, setTransactions] = useState([])
  const [categories, setCategories] = useState([])
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [totalElements, setTotalElements] = useState(0)

  const [type, setType] = useState('')
  const [categoryId, setCategoryId] = useState('')
  const [search, setSearch] = useState('')
  const [sortBy, setSortBy] = useState('transactionDate')
  const [sortDirection, setSortDirection] = useState('DESC')

  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [modalOpen, setModalOpen] = useState(false)
  const [editingId, setEditingId] = useState(null)
  const [form, setForm] = useState(initialForm)
  const [saving, setSaving] = useState(false)

  const loadTransactions = useCallback(async () => {
    setLoading(true)
    setError('')

    try {
      const params = {
        page,
        size: 10,
        sortBy,
        sortDirection,
      }

      if (type) params.type = type
      if (categoryId) params.categoryId = categoryId

      const result = await transactionService.getTransactions(params)

      setTransactions(result.content || [])
      setTotalPages(result.totalPages || 0)
      setTotalElements(result.totalElements || 0)
    } catch (err) {
      setError(
        err.response?.data?.message ||
        'Unable to load transactions. Please try again.',
      )
    } finally {
      setLoading(false)
    }
  }, [page, type, categoryId, sortBy, sortDirection])

  useEffect(() => {
    const timer = setTimeout(() => {
      loadTransactions()
    }, 0)

    return () => clearTimeout(timer)
  }, [loadTransactions])

  useEffect(() => {
    const timer = setTimeout(async () => {
      try {
        const result = await categoryService.getCategories()
        setCategories(result || [])
      } catch {
        setCategories([])
      }
    }, 0)

    return () => clearTimeout(timer)
  }, [])

  function updateFilter(setter, value) {
    setter(value)
    setPage(0)
  }

  function openCreate() {
    setError('')
    setEditingId(null)
    setForm({
      ...initialForm,
      transactionDate: new Date().toLocaleDateString('en-CA'),
      type: type || 'EXPENSE',
    })
    setModalOpen(true)
  }

  function openEdit(transaction) {
    setError('')
    setEditingId(transaction.id)

    setForm({
      amount: String(transaction.amount),
      type: transaction.type,
      description: transaction.description || '',
      transactionDate: transaction.transactionDate,
      categoryId: String(transaction.categoryId),
    })

    setModalOpen(true)
  }

  async function handleSubmit(event) {
    event.preventDefault()
    setSaving(true)
    setError('')

    try {
      const payload = {
        amount: Number(form.amount),
        type: form.type,
        description: form.description.trim() || null,
        transactionDate: form.transactionDate,
        categoryId: Number(form.categoryId),
      }

      if (editingId) {
        await transactionService.updateTransaction(editingId, payload)
      } else {
        await transactionService.createTransaction(payload)
      }

      setModalOpen(false)
      setEditingId(null)
      setPage(0)
      await loadTransactions()
    } catch (err) {
      setError(
        err.response?.data?.message ||
        'Unable to save the transaction.',
      )
    } finally {
      setSaving(false)
    }
  }

  async function handleDelete(id) {
    if (!window.confirm('Are you sure you want to delete this transaction?')) {
      return
    }

    try {
      await transactionService.deleteTransaction(id)
      await loadTransactions()
    } catch (err) {
      setError(
        err.response?.data?.message ||
        'Unable to delete the transaction.',
      )
    }
  }

  const filteredTransactions = transactions.filter((item) => {
    const query = search.trim().toLowerCase()

    if (!query) return true

    return (
      (item.description || '').toLowerCase().includes(query) ||
      (item.categoryName || '').toLowerCase().includes(query)
    )
  })

  return (
    <main className="min-h-screen bg-slate-50">
      <header className="border-b border-slate-200 bg-white px-5 py-5 sm:px-8">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4">
          <div>

            <h1 className="flex items-center gap-2 text-2xl font-bold text-slate-900">
              <Wallet className="text-emerald-600" />
              Transactions
            </h1>

            <p className="mt-1 text-sm text-slate-500">
              Manage your income and expenses, {user?.name || 'User'}.
            </p>
          </div>

          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={openCreate}
              className="flex items-center gap-2 rounded-xl bg-emerald-600 px-4 py-3 text-sm font-semibold text-white hover:bg-emerald-700"
            >
              <Plus size={18} /> Add transaction
            </button>

          </div>
        </div>
      </header>

      <div className="mx-auto max-w-7xl space-y-6 p-5 sm:p-8">
        <section className="grid gap-4 sm:grid-cols-3">
          <div className="rounded-2xl border border-slate-200 bg-white p-5">
            <p className="text-sm text-slate-500">Transactions found</p>
            <p className="mt-2 text-2xl font-bold text-slate-900">
              {totalElements}
            </p>
          </div>

          <div className="rounded-2xl border border-slate-200 bg-white p-5">
            <p className="text-sm text-slate-500">Current page</p>
            <p className="mt-2 text-2xl font-bold text-slate-900">
              {totalPages ? page + 1 : 0} / {totalPages}
            </p>
          </div>

          <div className="rounded-2xl border border-slate-200 bg-white p-5">
            <p className="text-sm text-slate-500">Page size</p>
            <p className="mt-2 text-2xl font-bold text-slate-900">10</p>
          </div>
        </section>

        {error && (
          <div role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-700">
            {error}
          </div>
        )}

        <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
          <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-lg font-bold text-slate-900">
              Transaction history
            </h2>

            <button
              type="button"
              onClick={loadTransactions}
              disabled={loading}
              className="flex items-center gap-2 rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-600 hover:bg-slate-50"
            >
              <RefreshCw size={15} className={loading ? 'animate-spin' : ''} />
              Refresh
            </button>
          </div>

          <div className="mb-5 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <div className="relative">
              <Search size={17} className="absolute left-3 top-3 text-slate-400" />
              <input
                aria-label="Search this page"
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                placeholder="Search this page"
                className="w-full rounded-xl border border-slate-200 py-2.5 pl-10 pr-3 text-sm outline-none focus:border-emerald-500"
              />
            </div>

            <select
              aria-label="Filter by type"
              value={type}
              onChange={(event) => {
                updateFilter(setType, event.target.value)
                setCategoryId('')
              }}
              className="rounded-xl border border-slate-200 px-3 py-2.5 text-sm"
            >
              <option value="">All transaction types</option>
              <option value="INCOME">Income</option>
              <option value="EXPENSE">Expense</option>
            </select>

            <select
              aria-label="Filter by category"
              value={categoryId}
              onChange={(event) => updateFilter(setCategoryId, event.target.value)}
              className="rounded-xl border border-slate-200 px-3 py-2.5 text-sm"
            >
              <option value="">All categories</option>
              {categories.filter((item) => !type || item.type === type).map((category) => (
                <option key={category.id} value={category.id}>
                  {category.name}
                </option>
              ))}
            </select>

            <select
              aria-label="Sort transactions"
              value={`${sortBy}:${sortDirection}`}
              onChange={(event) => {
                const [field, direction] = event.target.value.split(':')
                setSortBy(field)
                setSortDirection(direction)
                setPage(0)
              }}
              className="rounded-xl border border-slate-200 px-3 py-2.5 text-sm"
            >
              <option value="transactionDate:DESC">Newest first</option>
              <option value="transactionDate:ASC">Oldest first</option>
              <option value="amount:DESC">Highest amount</option>
              <option value="amount:ASC">Lowest amount</option>
            </select>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full min-w-[700px] text-left text-sm">
              <thead>
                <tr className="border-b border-slate-200 text-xs uppercase text-slate-400">
                  <th className="px-3 py-4">Date</th>
                  <th className="px-3 py-4">Description</th>
                  <th className="px-3 py-4">Category</th>
                  <th className="px-3 py-4">Type</th>
                  <th className="px-3 py-4 text-right">Amount</th>
                  <th className="px-3 py-4 text-right">Actions</th>
                </tr>
              </thead>

              <tbody>
                {loading ? (
                  <tr>
                    <td colSpan="6" className="py-12 text-center text-slate-500">
                      Loading transactions...
                    </td>
                  </tr>
                ) : filteredTransactions.length === 0 ? (
                  <tr>
                    <td colSpan="6" className="py-12 text-center text-slate-500">
                      No transactions found. Add your first transaction to get started.
                    </td>
                  </tr>
                ) : (
                  filteredTransactions.map((item) => (
                    <tr key={item.id} className="border-b border-slate-100 hover:bg-slate-50">
                      <td className="whitespace-nowrap px-3 py-4 text-slate-600">
                        {formatDate(item.transactionDate)}
                      </td>

                      <td className="px-3 py-4 font-medium text-slate-900">
                        {item.description || 'Untitled transaction'}
                      </td>

                      <td className="px-3 py-4 text-slate-600">
                        {item.categoryName || 'Uncategorized'}
                      </td>

                      <td className="px-3 py-4">
                        <span className={`inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-semibold ${
                          item.type === 'INCOME'
                            ? 'bg-emerald-50 text-emerald-700'
                            : 'bg-rose-50 text-rose-700'
                        }`}>
                          {item.type === 'INCOME'
                            ? <ArrowDownLeft size={13} />
                            : <ArrowUpRight size={13} />}
                          {item.type}
                        </span>
                      </td>

                      <td className={`whitespace-nowrap px-3 py-4 text-right font-semibold ${
                        item.type === 'INCOME' ? 'text-emerald-700' : 'text-rose-700'
                      }`}>
                        {item.type === 'INCOME' ? '+' : '-'}
                        {formatCurrency(item.amount)}
                      </td>

                      <td className="px-3 py-4">
                        <div className="flex justify-end gap-2">
                          <button
                            type="button"
                            onClick={() => openEdit(item)}
                            aria-label="Edit transaction"
                            className="rounded-lg p-2 text-slate-500 hover:bg-emerald-50 hover:text-emerald-700"
                          >
                            <Edit2 size={16} />
                          </button>

                          <button
                            type="button"
                            onClick={() => handleDelete(item.id)}
                            aria-label="Delete transaction"
                            className="rounded-lg p-2 text-slate-500 hover:bg-rose-50 hover:text-rose-700"
                          >
                            <Trash2 size={16} />
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>

          <div className="mt-5 flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-4">
            <p className="text-sm text-slate-500">
              {totalElements} total transactions
            </p>

            <div className="flex items-center gap-2">
              <button
                type="button"
                disabled={page === 0 || loading}
                onClick={() => setPage((value) => value - 1)}
                className="rounded-lg border border-slate-200 p-2 disabled:opacity-40"
                aria-label="Previous page"
              >
                <ArrowLeft size={17} />
              </button>

              <span className="px-2 text-sm text-slate-600">
                Page {totalPages ? page + 1 : 0} of {totalPages}
              </span>

              <button
                type="button"
                disabled={page + 1 >= totalPages || loading}
                onClick={() => setPage((value) => value + 1)}
                className="rounded-lg border border-slate-200 p-2 disabled:opacity-40"
                aria-label="Next page"
              >
                <ArrowRight size={17} />
              </button>
            </div>
          </div>
        </section>
      </div>

      {modalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-slate-950/50 p-4">
          <section role="dialog" aria-modal="true" aria-labelledby="transaction-heading" className="my-auto w-full max-w-lg rounded-2xl bg-white p-6 shadow-xl">
            <div className="mb-5 flex items-center justify-between">
              <h2 id="transaction-heading" className="text-xl font-bold text-slate-900">
                {editingId ? 'Edit transaction' : 'Add transaction'}
              </h2>

              <button
                type="button"
                onClick={() => setModalOpen(false)}
                aria-label="Close form"
                className="rounded-lg p-2 text-slate-400 hover:bg-slate-100"
              >
                <X size={19} />
              </button>
            </div>

            {error && <p role="alert" className="mb-4 text-sm text-red-700">{error}</p>}
            <form onSubmit={handleSubmit} className="space-y-4">
              <div>
                <label htmlFor="transaction-type" className="mb-2 block text-sm font-medium text-slate-700">
                  Transaction type
                </label>
                <select
                  id="transaction-type"
                  required
                  value={form.type}
                  onChange={(event) => {
                    const nextType = event.target.value
                    setForm((current) => ({
                      ...current,
                      type: nextType,
                      categoryId: '',
                    }))
                  }}
                  className="w-full rounded-xl border border-slate-200 px-4 py-3 text-sm"
                >
                  <option value="EXPENSE">Expense</option>
                  <option value="INCOME">Income</option>
                </select>
              </div>

              <div>
                <label htmlFor="transaction-amount" className="mb-2 block text-sm font-medium text-slate-700">
                  Amount (₹)
                </label>
                <input
                  id="transaction-amount"
                  type="number"
                  required
                  min="0.01"
                  max="9999999999999.99"
                  step="0.01"
                  value={form.amount}
                  onChange={(event) => setForm({
                    ...form,
                    amount: event.target.value,
                  })}
                  placeholder="Enter amount"
                  className="w-full rounded-xl border border-slate-200 px-4 py-3 text-sm"
                />
              </div>

              <div>
                <label htmlFor="transaction-category" className="mb-2 block text-sm font-medium text-slate-700">
                  Category
                </label>
                <select
                  id="transaction-category"
                  required
                  value={form.categoryId}
                  onChange={(event) => setForm({
                    ...form,
                    categoryId: event.target.value,
                  })}
                  className="w-full rounded-xl border border-slate-200 px-4 py-3 text-sm"
                >
                  <option value="">Select category</option>
                  {categories
                    .filter((category) => category.type === form.type)
                    .map((category) => (
                      <option key={category.id} value={category.id}>
                        {category.name}
                      </option>
                    ))}
                </select>

                {!categories.some((item) => item.type === form.type) && (
                  <p className="mt-2 text-xs text-amber-700">
                    No categories available for this transaction type.
                    Create a category before adding this transaction.
                  </p>
                )}
              </div>

              <div>
                <label htmlFor="transaction-date" className="mb-2 block text-sm font-medium text-slate-700">
                  Date
                </label>
                <input
                  id="transaction-date"
                  type="date"
                  required
                  value={form.transactionDate}
                  onChange={(event) => setForm({
                    ...form,
                    transactionDate: event.target.value,
                  })}
                  className="w-full rounded-xl border border-slate-200 px-4 py-3 text-sm"
                />
              </div>

              <div>
                <label htmlFor="transaction-description" className="mb-2 block text-sm font-medium text-slate-700">
                  Description (optional)
                </label>
                <textarea
                  id="transaction-description"
                  maxLength={500}
                  rows={3}
                  value={form.description}
                  onChange={(event) => setForm({
                    ...form,
                    description: event.target.value,
                  })}
                  placeholder="What was this transaction for?"
                  className="w-full resize-none rounded-xl border border-slate-200 px-4 py-3 text-sm"
                />
              </div>

              <div className="flex justify-end gap-3 pt-2">
                <button
                  type="button"
                  onClick={() => setModalOpen(false)}
                  className="rounded-xl border border-slate-200 px-4 py-3 text-sm font-medium text-slate-600"
                >
                  Cancel
                </button>

                <button
                  type="submit"
                  disabled={saving || categories.filter((item) => item.type === form.type).length === 0}
                  className="rounded-xl bg-emerald-600 px-5 py-3 text-sm font-semibold text-white hover:bg-emerald-700 disabled:opacity-50"
                >
                  {saving ? 'Saving...' : editingId ? 'Save changes' : 'Add transaction'}
                </button>
              </div>
            </form>
          </section>
        </div>
      )}
    </main>
  )
}

export default Transactions
