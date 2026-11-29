import { Outlet } from 'react-router'
import { useAuth } from '../../auth/useAuth'
import { InlineAlert } from '../feedback/Feedback'

export default function PublicLayout() {
  const { notice, dismissNotice } = useAuth()
  return <main className="auth-container"><div className="auth-box">
    <h1 className="logo">FitCore</h1>
    <InlineAlert onDismiss={dismissNotice}>{notice}</InlineAlert>
    <Outlet />
  </div></main>
}
