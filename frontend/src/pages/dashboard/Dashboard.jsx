
import { useCallback, useEffect, useState } from 'react'
import {
  AlertCircle,
  CalendarDays,
  LayoutDashboard,
  RefreshCw,
} from 'lucide-react'

import { useAuth } from '../../context/useAuth'
import dashboardService from '../../services/dashboardService'

import StatCard from '../../components/dashboard/StatCard'
import IncomeExpenseChart from '../../components/dashboard/IncomeExpenseChart'
import CategoryExpenseChart from '../../components/dashboard/CategoryExpenseChart'
import RecentTransactions from '../../components/dashboard/RecentTransactions'

const PERIODS = [
  { value: 'YEAR', label: 'This year' },
  { value: 'MONTH', label: 'This month' },
  { value: 'LAST_6_MONTHS', label: 'Last 6 months' },
  { value: 'LAST_12_MONTHS', label: 'Last 12 months' },
]

function Dashboard() {
  const { user } = useAuth()

  const [period, setPeriod] = useState('YEAR')
  const [dashboard, setDashboard] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [refreshKey, setRefreshKey] = useState(0)

  const loadDashboard = useCallback(async (signal) => {
    try {
      const response = await dashboardService.getDashboard(
        { period },
        { signal },
      )

      if (!signal.aborted) {
        setDashboard(response)
        setError('')
      }
    } catch (requestError) {
      if (!signal.aborted) {
        setError(
          requestError.response?.data?.message ||
          'Unable to load your dashboard. Please try again.',
        )
      }
    } finally {
      if (!signal.aborted) {
        setLoading(false)
      }
    }
  }, [period])

  useEffect(() => {
    const controller = new AbortController()

    const timer = setTimeout(() => {
      setLoading(true)
      setError('')
      loadDashboard(controller.signal)
    }, 0)

    return () => {
      clearTimeout(timer)
      controller.abort()
    }
  }, [loadDashboard, refreshKey])

  const summary = dashboard?.summary || {
    totalIncome: 0,
    totalExpenses: 0,
    netBalance: 0,
  }

  return (
    <main className="min-h-screen bg-slate-50">
      <header className="border-b border-slate-200 bg-white px-5 py-5 sm:px-8">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4">
          <div>
            <div className="flex items-center gap-2">
              <LayoutDashboard size={21} className="text-emerald-600" />
              <h1 className="text-xl font-bold text-slate-900">
                Dashboard
              </h1>
            </div>

            <p className="mt-1 text-sm text-slate-500">
              Welcome back, {user?.name || 'User'}!
              {' '}Here's your financial overview.
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <div className="flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-3">
              <CalendarDays size={17} className="text-slate-400" />

              <select
                aria-label="Dashboard reporting period"
                value={period}
                onChange={(event) => setPeriod(event.target.value)}
                className="bg-transparent py-2.5 text-sm font-medium text-slate-700 outline-none"
              >
                {PERIODS.map((option) => (
                  <option key={option.value} value={option.value}>
                    {option.label}
                  </option>
                ))}
              </select>
            </div>

            <button
              type="button"
              onClick={() => setRefreshKey((key) => key + 1)}
              disabled={loading}
              className="flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-3 py-2.5 text-sm font-medium text-slate-600 hover:bg-slate-50 disabled:opacity-50"
            >
              <RefreshCw
                size={16}
                className={loading ? 'animate-spin' : ''}
              />
              Refresh
            </button>
          </div>
        </div>
      </header>

      <div className="mx-auto max-w-7xl space-y-6 p-5 sm:p-8">
        {error && (
          <div
            role="alert"
            className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-700"
          >
            <div className="flex items-center gap-2">
              <AlertCircle size={18} />
              {error}
            </div>

            <button
              type="button"
              onClick={() => setRefreshKey((key) => key + 1)}
              className="font-semibold underline"
            >
              Try again
            </button>
          </div>
        )}

        {loading && !dashboard ? (
          <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
            {[1, 2, 3].map((item) => (
              <div
                key={item}
                className="h-36 animate-pulse rounded-2xl bg-slate-200"
              />
            ))}
          </div>
        ) : (
          <>
            <section className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
              <StatCard type="income" value={summary.totalIncome} />
              <StatCard type="expenses" value={summary.totalExpenses} />
              <StatCard type="balance" value={summary.netBalance} />
            </section>

            <section className="grid gap-6 lg:grid-cols-3">
              <div className="lg:col-span-2">
                <IncomeExpenseChart
                  data={dashboard?.monthlySummaries || []}
                />
              </div>

              <CategoryExpenseChart
                data={dashboard?.categoryExpenses || []}
              />
            </section>

            <RecentTransactions
              data={dashboard?.recentTransactions || []}
            />

            {dashboard && (
              <p className="text-center text-xs text-slate-400">
                Reporting period: {dashboard.startDate} to {dashboard.endDate}
              </p>
            )}
          </>
        )}
      </div>
    </main>
  )
}

export default Dashboard
