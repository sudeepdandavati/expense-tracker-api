import {
  ArrowDownLeft,
  ArrowUpRight,
  Wallet,
} from 'lucide-react'

import { formatCurrency } from '../../utils/formatCurrency'

const configurations = {
  income: {
    label: 'Total Income',
    icon: ArrowDownLeft,
    iconClass: 'bg-emerald-100 text-emerald-700',
    valueClass: 'text-emerald-700',
  },
  expenses: {
    label: 'Total Expenses',
    icon: ArrowUpRight,
    iconClass: 'bg-rose-100 text-rose-700',
    valueClass: 'text-rose-700',
  },
  balance: {
    label: 'Net Balance',
    icon: Wallet,
    iconClass: 'bg-blue-100 text-blue-700',
    valueClass: 'text-slate-900',
  },
}

function StatCard({ type, value }) {
  const config = configurations[type]
  const Icon = config.icon

  return (
    <article className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
      <div className="flex items-center justify-between">
        <p className="text-sm font-medium text-slate-500">
          {config.label}
        </p>

        <div className={`rounded-xl p-2.5 ${config.iconClass}`}>
          <Icon size={20} />
        </div>
      </div>

      <p className={`mt-5 text-2xl font-bold tracking-tight ${config.valueClass}`}>
        {formatCurrency(value)}
      </p>

      <p className="mt-2 text-xs text-slate-400">
        Selected reporting period
      </p>
    </article>
  )
}

export default StatCard