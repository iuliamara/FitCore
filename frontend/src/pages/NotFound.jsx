import { Link } from 'react-router'
import { useAuth } from '../auth/useAuth'
import { dashboardFor } from '../app/routing/navigation'
import Brand from '../components/layout/Brand'

export default function NotFound() {
  const { authenticated, role } = useAuth()
  return <main className="auth-container"><div className="auth-box">
    <h1 className="app-brand" aria-label="FitCore"><Brand /></h1>
    <h2>Pagina nu a fost găsită</h2>
    <p className="subtitle">Adresa introdusă nu corespunde unei pagini FitCore.</p>
    <Link className="btn-secondary" to={authenticated ? dashboardFor(role) : '/login'} replace>
      {authenticated ? 'Înapoi la tabloul de bord' : 'Autentificare'}
    </Link>
  </div></main>
}
