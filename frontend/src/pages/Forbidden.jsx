import { Link } from 'react-router'
import { useAuth } from '../auth/useAuth'
import { dashboardFor } from '../app/routing/navigation'
import Brand from '../components/layout/Brand'

export default function Forbidden() {
  const { role } = useAuth()
  return <main className="auth-container"><div className="auth-box">
    <h1 className="app-brand" aria-label="FitCore"><Brand /></h1>
    <h2>Acces interzis</h2>
    <p className="subtitle" role="alert">Nu ai permisiunea de a accesa această pagină.</p>
    <Link className="btn-secondary" to={dashboardFor(role)} replace>Înapoi la tabloul de bord</Link>
  </div></main>
}
