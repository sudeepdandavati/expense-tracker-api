import { Outlet } from 'react-router-dom'

import AppNavigation from './AppNavigation'

function AppLayout() {
  return (
    <div className="min-h-screen bg-slate-50">
      <AppNavigation />

      <Outlet />
    </div>
  )
}

export default AppLayout
