import { matchPath, Outlet, useLocation } from 'react-router'
import Sidebar from '../Sidebar'
import { InlineAlert } from '../feedback/Feedback'
import { useAuth } from '../../auth/useAuth'
import { navigation } from '../../app/routing/navigation'

export default function AppShell() {
  const { account, role, notice, dismissNotice } = useAuth()
  const { pathname } = useLocation()
  const demo = navigation[role]?.find(item => matchPath(item.path, pathname))?.demo
  return <div className="app-layout" key={account.id}>
    <a className="skip-link" href="#main-content">Sari la conținut</a>
    <Sidebar />
    <main className="main-content" id="main-content">
      <InlineAlert onDismiss={dismissNotice}>{notice}</InlineAlert>
      {demo && <InlineAlert tone="info">Pagină demonstrativă: datele și acțiunile afișate nu sunt conectate la servicii reale.</InlineAlert>}
      <Outlet />
    </main>
  </div>
}
