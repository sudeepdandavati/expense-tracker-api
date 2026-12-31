import { Wallet } from 'lucide-react'

function AuthLayout({ children, title, subtitle }) {
  return (
    <main className="flex min-h-screen bg-slate-50">
      <section className="hidden w-1/2 flex-col justify-between bg-slate-950 p-12 text-white lg:flex">
        <div className="flex items-center gap-3">
          <div className="rounded-xl bg-emerald-500 p-2.5">
            <Wallet size={25} />
          </div>
          <span className="text-xl font-bold tracking-tight">
            ExpenseTracker
          </span>
        </div>

        <div className="max-w-lg">
          <p className="mb-5 text-sm font-semibold uppercase tracking-widest text-emerald-400">
            Take control of your finances
          </p>

          <h1 className="text-5xl font-bold leading-tight tracking-tight">
            Make every rupee count.
          </h1>

          <p className="mt-6 text-lg leading-8 text-slate-400">
            Track your income, manage expenses and understand
            your spending with one simple financial dashboard.
          </p>

          <div className="mt-10 grid grid-cols-3 gap-4">
            <div className="rounded-xl border border-slate-800 p-4">
              <p className="text-2xl font-bold text-emerald-400">01</p>
              <p className="mt-2 text-sm text-slate-400">Track spending</p>
            </div>

            <div className="rounded-xl border border-slate-800 p-4">
              <p className="text-2xl font-bold text-emerald-400">02</p>
              <p className="mt-2 text-sm text-slate-400">Manage budgets</p>
            </div>

            <div className="rounded-xl border border-slate-800 p-4">
              <p className="text-2xl font-bold text-emerald-400">03</p>
              <p className="mt-2 text-sm text-slate-400">Build savings</p>
            </div>
          </div>
        </div>

        <p className="text-sm text-slate-500">
          Personal finance management made simple.
        </p>
      </section>

      <section className="flex flex-1 items-center justify-center px-5 py-12 sm:px-10">
        <div className="w-full max-w-md">
          <div className="mb-8 flex items-center gap-3 lg:hidden">
            <div className="rounded-xl bg-emerald-600 p-2.5 text-white">
              <Wallet size={23} />
            </div>
            <span className="text-xl font-bold text-slate-900">
              ExpenseTracker
            </span>
          </div>

          <div className="mb-8">
            <h2 className="text-3xl font-bold tracking-tight text-slate-900">
              {title}
            </h2>

            <p className="mt-2 text-sm leading-6 text-slate-500">
              {subtitle}
            </p>
          </div>

          {children}

          <p className="mt-10 text-center text-xs text-slate-400">
            © {new Date().getFullYear()} ExpenseTracker. All rights reserved.
          </p>
        </div>
      </section>
    </main>
  )
}

export default AuthLayout