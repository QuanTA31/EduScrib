import { Navigate, Outlet, useLocation } from 'react-router'
import { homeFor, HOME_BY_ROLE, needsTwoFactorSetup, useAuthStore } from '../stores/authStore.js'
import { Spinner } from '../components/ui/Feedback.jsx'

export function FullScreenLoader() {
  return (
    <div className="flex min-h-dvh items-center justify-center bg-app">
      <Spinner className="size-6" />
    </div>
  )
}

/**
 * Protects a route subtree for one role; forces the password change / display name screens when required, and keeps
 * an admin who must set up 2FA on /admin/security.
 */
export function RequireRole({ role }) {
  const { initialized, user } = useAuthStore()
  const location = useLocation()
  if (!initialized) return <FullScreenLoader />
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname }} />
  if (user.mustChangePassword) return <Navigate to="/change-password" replace />
  if (user.needsDisplayName) return <Navigate to="/welcome" replace />
  if (user.role !== role) return <Navigate to={HOME_BY_ROLE[user.role]} replace />
  if (needsTwoFactorSetup(user) && location.pathname !== '/admin/security') return <Navigate to="/admin/security" replace />
  return <Outlet />
}

export function RequireLogin() {
  const { initialized, user } = useAuthStore()
  if (!initialized) return <FullScreenLoader />
  if (!user) return <Navigate to="/login" replace />
  return <Outlet />
}

/** Login/register pages: logged-in users go straight to their home. */
export function GuestOnly() {
  const { initialized, user } = useAuthStore()
  if (!initialized) return <FullScreenLoader />
  if (user) return <Navigate to={homeFor(user)} replace />
  return <Outlet />
}
