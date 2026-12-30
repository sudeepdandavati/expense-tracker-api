import {
  ArrowDownLeft,
  ArrowUpRight,
  ReceiptText,
} from 'lucide-react'

import {
  formatCurrency,
  formatDate,
} from '../../utils/formatCurrency'

function RecentTransactions({ data = [] }) {
  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
      <div className="mb-5">
        <h2 className="text-lg font-bold text-slate-900">
          Recent Transactions
        </h2>
        <p className="mt-1 text-sm text-slate-500">
          Your latest financial activity
        </p>
      </div>

      {data.length === 0 ? (
        <div className="flex flex-col items-center justify-center py-12 text-center">
          <ReceiptText size={32} className="text-slate-300" />
          <p className="mt-3 font-medium text-slate-600">
            No transactions yet
          </p>
          <p className="mt-1 text-sm text-slate-400">
            Your transactions will appear here.
          </p>
        </div>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full min-w-[520px] text-left">
            <thead>
              <tr className="border-b border-slate-100 text-xs uppercase tracking-wide text-slate-400">
                <th className="pb-3 font-medium">Description</th>
                <th className="pb-3 font-medium">Category</th>
                <th className="pb-3 font-medium">Date</th>
                <th className="pb-3 text-right font-medium">Amount</th>
              </tr>
            </thead>

            <tbody>
              {data.map((transaction) => {
                const isIncome = transaction.type === 'INCOME'
                const Icon = isIncome ? ArrowDownLeft : ArrowUpRight

                return (
                  <tr
                    key={transaction.id}
                    className="border-b border-slate-50 last:border-0"
                  >
                    <td className="py-4">
                      <div className="flex items-center gap-3">
                        <span className={`rounded-lg p-2 ${
                          isIncome
                            ? 'bg-emerald-50 text-emerald-600'
                            : 'bg-rose-50 text-rose-600'
                        }`}>
                          <Icon size={17} />
                        </span>

                        <span className="max-w-40 truncate text-sm font-medium text-slate-800">
                          {transaction.description || 'Untitled transaction'}
                        </span>
                      </div>
                    </td>

                    <td className="py-4 text-sm text-slate-500">
                      {transaction.categoryName || 'Uncategorized'}
                    </td>

                    <td className="py-4 text-sm text-slate-500">
                      {formatDate(transaction.transactionDate)}
                    </td>

                    <td className={`py-4 text-right text-sm font-semibold ${
                      isIncome ? 'text-emerald-600' : 'text-rose-600'
                    }`}>
                      {isIncome ? '+' : '-'}
                      {formatCurrency(transaction.amount)}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}

export default RecentTransactions