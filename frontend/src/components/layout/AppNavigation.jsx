import {
  FolderOpen,
  LayoutDashboard,
  LogOut,
  ReceiptText,
  Wallet,
} from 'lucide-react'

import { NavLink, useNavigate } from 'react-router-dom'

import { useAuth } from '../../context/useAuth'

const navigationItems = [
  {
    label: 'Dashboard',
    path: '/dashboard',
    icon: LayoutDashboard,
  },
  {
    label: 'Transactions',
    path: '/transactions',
    icon: ReceiptText,
  },
  {
    label: 'Categories',
    path: '/categories',
    icon: FolderOpen,
  },
]

function AppNavigation() {
  const { logout } = useAuth()
  const navigate = useNavigate()

  function handleLogout() {
    logout()
    navigate('/login', { replace: true })
  }

  return (
    <header className="border-b border-slate-200 bg-white">
      <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4 px-5 py-4 sm:px-8">
        <NavLink
          to="/dashboard"
          className="flex items-center gap-3"
        >
          <div className="rounded-xl bg-emerald-600 p-2.5 text-white">
            <Wallet size={23} />
          </div>

          <div>
            <p className="text-base font-bold text-slate-900">
              Expense Tracker
            </p>

            <p className="text-xs text-slate-500">
              Personal finance manager
            </p>
          </div>
        </NavLink>

        <nav
          aria-label="Main navigation"
          className="flex flex-wrap items-center gap-2"
        >
          {navigationItems.map((item) => {
            const Icon = item.icon

            return (
              <NavLink
                key={item.path}
                to={item.path}
                end
                className={({ isActive }) =>
                  `flex items-center gap-2 rounded-xl px-3 py-2.5 text-sm font-medium transition-colors ${
                    isActive
                      ? 'bg-emerald-600 text-white shadow-sm'
                      : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900'
                  }`
                }
              >
                <Icon size={17} />
                {item.label}
              </NavLink>
            )
          })}

          <button
            type="button"
            onClick={handleLogout}
            className="flex items-center gap-2 rounded-xl border border-slate-200 px-3 py-2.5 text-sm font-medium text-slate-600 transition-colors hover:border-rose-200 hover:bg-rose-50 hover:text-rose-700"
          >
            <LogOut size={17} />
            Sign out
          </button>
        </nav>
      </div>
    </header>
  )
}

export default AppNavigation
