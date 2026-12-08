import { CalendarDays, CreditCard, LayoutDashboard, UsersRound, Wallet } from 'lucide-react'
import { OperationsHeader, OperationsLink, OperationsMetrics, OperationsSection } from '../components/operations/OperationsUI'

const unavailableMetrics = [
  { icon: UsersRound, label: 'Clienți activi' },
  { icon: CreditCard, label: 'Abonamente vândute' },
  { icon: Wallet, label: 'Venit lunar' },
  { icon: CalendarDays, label: 'Clase programate' },
]

export default function AdminDashboard() {
  return <div className="ops-page">
    <OperationsHeader icon={LayoutDashboard} title="Panou administrativ" description="Indicatori operaționali și acces la gestionarea ofertelor.">
      <OperationsLink to="/admin/subscriptions">Gestionează ofertele</OperationsLink>
    </OperationsHeader>
    <OperationsMetrics items={unavailableMetrics} label="Indicatori indisponibili în pagina demonstrativă" />
    <div className="ops-columns">
      <OperationsSection id="admin-dashboard-reports" title="Vânzări și venituri"
        action={<OperationsLink to="/admin/reports">Vezi rapoartele</OperationsLink>}>
        <p className="ops-muted">Datele despre vânzări și venituri nu sunt disponibile pe această pagină demonstrativă.</p>
      </OperationsSection>
      <OperationsSection id="admin-dashboard-users" title="Utilizatori înregistrați recent"
        action={<OperationsLink to="/admin/users">Vezi pagina utilizatorilor</OperationsLink>}>
        <p className="ops-muted">Lista de utilizatori nu este conectată la datele reale.</p>
      </OperationsSection>
    </div>
  </div>
}
