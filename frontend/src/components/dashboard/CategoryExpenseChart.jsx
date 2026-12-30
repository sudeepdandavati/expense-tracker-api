import {
  Cell,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
} from 'recharts'

import { formatCurrency } from '../../utils/formatCurrency'

const COLORS = [
  '#10b981',
  '#3b82f6',
  '#f59e0b',
  '#f43f5e',
  '#8b5cf6',
  '#06b6d4',
  '#f97316',
  '#64748b',
]

function CategoryExpenseChart({ data = [] }) {
  const total = data.reduce(
    (sum, item) => sum + Number(item.totalExpense || 0),
    0,
  )

  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
      <div className="mb-5">
        <h2 className="text-lg font-bold text-slate-900">
          Spending by Category
        </h2>
        <p className="mt-1 text-sm text-slate-500">
          Expense distribution
        </p>
      </div>

      {data.length === 0 ? (
        <div className="flex h-64 items-center justify-center text-sm text-slate-400">
          No category expenses available yet.
        </div>
      ) : (
        <>
          <div className="relative h-56">
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={data}
                  dataKey="totalExpense"
                  nameKey="categoryName"
                  innerRadius={65}
                  outerRadius={95}
                  paddingAngle={3}
                >
                  {data.map((item, index) => (
                    <Cell
                      key={item.categoryId ?? item.categoryName}
                      fill={COLORS[index % COLORS.length]}
                    />
                  ))}
                </Pie>

                <Tooltip
                  formatter={(value) => formatCurrency(value)}
                />
              </PieChart>
            </ResponsiveContainer>

            <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
              <span className="text-xs text-slate-400">
                Total spent
              </span>
              <span className="mt-1 text-lg font-bold text-slate-900">
                {formatCurrency(total)}
              </span>
            </div>
          </div>

          <div className="mt-4 space-y-3">
            {data.map((item, index) => (
              <div
                key={item.categoryId ?? item.categoryName}
                className="flex items-center justify-between gap-3 text-sm"
              >
                <div className="flex min-w-0 items-center gap-2">
                  <span
                    className="h-3 w-3 shrink-0 rounded-full"
                    style={{
                      backgroundColor: COLORS[index % COLORS.length],
                    }}
                  />
                  <span className="truncate text-slate-600">
                    {item.categoryName}
                  </span>
                </div>

                <span className="shrink-0 font-semibold text-slate-800">
                  {formatCurrency(item.totalExpense)}
                </span>
              </div>
            ))}
          </div>
        </>
      )}
    </section>
  )
}

export default CategoryExpenseChart