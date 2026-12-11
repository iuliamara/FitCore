import { CalendarDays, CreditCard, LayoutDashboard, UserRoundCheck, UsersRound, Wallet } from 'lucide-react'
import { useCallback } from 'react'
import { OperationsHeader, OperationsLink, OperationsMetrics, OperationsSection } from '../components/operations/OperationsUI'
import { LoadingState, ErrorState } from '../components/feedback/Feedback'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useResourceEvents } from '../hooks/useResourceEvents'
import { formatMoney } from '../utils/membership'
import api from '../../api'

export default function AdminDashboard() {
  const load = useCallback(async signal => (await api.get('/admin/dashboard', { signal })).data, [])
  const { data, loading, error, reload, refresh } = useAsyncResource(load, null)
  useResourceEvents(refresh, 'admin-changed classes-changed')
  const metrics = data ? [
    { icon: UsersRound, label: 'Utilizatori înregistrați', value: data.totalUsers },
    { icon: UserRoundCheck, label: 'Membri cu abonament activ', value: data.activeMembers },
    { icon: Wallet, label: 'Venit lunar · Stripe Sandbox', value: formatMoney(data.monthlyRevenueBani, data.currency) },
    { icon: CreditCard, label: 'Abonamente plătite luna aceasta', value: data.subscriptionsPurchasedThisMonth },
    { icon: CalendarDays, label: 'Clase viitoare', value: data.upcomingClasses },
    { icon: UsersRound, label: 'Antrenori înregistrați', value: data.totalTrainers },
  ] : []
  const month = data && new Intl.DateTimeFormat('ro-RO', { month: 'long', year: 'numeric' })
    .format(new Date(data.month + '-01T12:00:00'))

  return <div className="ops-page">
    <OperationsHeader icon={LayoutDashboard} title="Panou administrativ" description="Indicatori operaționali calculați din datele înregistrate.">
      <OperationsLink to="/admin/subscriptions">Gestionează ofertele</OperationsLink>
    </OperationsHeader>
    {error ? <ErrorState error={error} onRetry={reload} /> : loading ? <LoadingState /> : data && <>
      <OperationsMetrics items={metrics} label="Indicatori administrativi" />
      <div className="ops-columns">
        <OperationsSection id="admin-dashboard-revenue" title="Venituri verificate · Stripe Sandbox">
          <p className="ops-muted">{month} · {data.timeZone}</p>
          <p>Plăți de test Stripe, fără încasări reale. Totalul include achizițiile și reînnoirile plătite în această lună, la valoarea istorică verificată.</p>
          <p className="ops-muted">Abonamentele simulate și plățile neconfirmate sunt excluse.</p>
          {data.subscriptionsPurchasedThisMonth === 0 && <p className="ops-muted">Nu există plăți Stripe verificate în această lună.</p>}
        </OperationsSection>
        <OperationsSection id="admin-dashboard-users" title="Conturi și abonamente"
          action={<OperationsLink to="/admin/users">Vezi utilizatorii</OperationsLink>}>
          <p className="ops-muted">Consultă membrii, antrenorii și administratorii, cu starea abonamentelor și numărul solicitărilor de antrenorat.</p>
        </OperationsSection>
      </div>
    </>}
  </div>
}
