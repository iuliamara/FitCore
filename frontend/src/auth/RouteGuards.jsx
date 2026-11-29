import { Navigate, Outlet } from 'react-router'
import { useAuth } from './useAuth'
import { dashboardFor } from '../app/routing/navigation'
import { ErrorState, LoadingState } from '../components/feedback/Feedback'

function Initialization({ auth }) {
  return auth.status === 'error'
    ? <ErrorState message="Sesiunea nu a putut fi verificată. Serverul nu este disponibil. Reîncearcă." onRetry={auth.refreshAccount} />
    : <LoadingState>Se verifică sesiunea...</LoadingState>
}

export function RequireAuth() {
  const auth = useAuth()
  if (auth.status === 'loading' || auth.status === 'error') return <Initialization auth={auth} />
  return auth.authenticated ? <Outlet /> : <Navigate to="/login" replace />
}

export function RequireRole({ role }) {
  const auth = useAuth()
  return auth.role === role ? <Outlet /> : <Navigate to="/forbidden" replace />
}

export function PublicOnly() {
  const auth = useAuth()
  if (auth.status === 'loading' || auth.status === 'error') return <Initialization auth={auth} />
  const destination = auth.pending === 'registration-redirect' ? '/member/profile' : dashboardFor(auth.role)
  return auth.authenticated ? <Navigate to={destination} replace /> : <Outlet />
}

export function RootRedirect() {
  const auth = useAuth()
  if (auth.status === 'loading' || auth.status === 'error') return <Initialization auth={auth} />
  return <Navigate to={auth.authenticated ? dashboardFor(auth.role) : '/login'} replace />
}
