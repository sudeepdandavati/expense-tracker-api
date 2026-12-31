import { Suspense } from 'react'
import { Outlet } from 'react-router-dom'

import AppNavigation from './AppNavigation'

function AppLayout() {
  return (
    <div className="min-h-screen bg-slate-50">
      <AppNavigation />

      <Suspense fallback={<p role="status" className="p-6 text-slate-700">Loading page…</p>}>
        <Outlet />
      </Suspense>
    </div>
  )
}

export default AppLayout
