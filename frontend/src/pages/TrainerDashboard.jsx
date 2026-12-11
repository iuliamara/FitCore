import { CalendarCheck, CalendarDays, LayoutDashboard, UserRoundPlus, UsersRound } from 'lucide-react'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { ClientRequests, OperationsHeader, OperationsLink, OperationsMetrics, OperationsSection } from '../components/operations/OperationsUI'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useResourceEvents } from '../hooks/useResourceEvents'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function TrainerDashboard() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const [pendingId, setPendingId] = useState(null)

  const load = useCallback(async signal => {
    const [stats, pending, upcoming] = await Promise.all([
      api.get('/trainer/'+account.id+'/dashboard-stats', { signal }),
      api.get('/colaborari/trainer/'+account.id+'/pending', { signal }),
      api.get('/trainer/'+account.id+'/upcoming-classes', { signal }),
    ])
    return { stats: stats.data, pendingRequests: pending.data, upcomingClasses: upcoming.data }
  }, [account.id])
  const { data, loading, error: loadError, reload, refresh } = useAsyncResource(load, { stats: {}, pendingRequests: [], upcomingClasses: [] })
  useResourceEvents(refresh, 'classes-changed coaching-changed')
  const { stats, pendingRequests, upcomingClasses } = data
  const handleAccept = async id => {
    setPendingId(id)
    clearFeedback()
    try { await api.put('/colaborari/'+id+'/accept'); await reload(); showSuccess('Cererea a fost acceptată.') }
    catch (error) { showError(businessErrorMessage(error, 'Cererea nu a putut fi acceptată.')) }
    finally { setPendingId(null) }
  }
  const handleReject = async id => {
    setPendingId(id)
    clearFeedback()
    try { await api.put('/colaborari/'+id+'/reject'); await reload(); showSuccess('Cererea a fost respinsă.') }
    catch (error) { showError(businessErrorMessage(error, 'Cererea nu a putut fi respinsă.')) }
    finally { setPendingId(null) }
  }
  const metrics = [
    { icon: UsersRound, label: 'Clienți activi', value: stats.activeClients },
    { icon: UserRoundPlus, label: 'Solicitări noi', value: stats.pendingRequests },
    { icon: CalendarDays, label: 'Clase create', value: stats.classesCreated },
    { icon: CalendarCheck, label: 'Clase viitoare', value: stats.upcomingClasses },
  ]

  return <div className="ops-page">
    <OperationsHeader icon={LayoutDashboard} title={'Bun venit, ' + account.nume + '!'} description="Urmărește solicitările și clasele tale viitoare.">
      <OperationsLink to="/trainer/plans">Planuri de antrenament</OperationsLink>
    </OperationsHeader>
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    {loadError ? <ErrorState error={loadError} onRetry={reload} /> : loading ? <LoadingState /> : <>
      <OperationsMetrics items={metrics} label="Indicatori antrenor" />
      <div className="ops-columns">
        <OperationsSection id="trainer-dashboard-requests" title="Solicitări noi"
          action={<OperationsLink to="/trainer/clients">Vezi clienții</OperationsLink>}>
          <ClientRequests requests={pendingRequests} onAccept={handleAccept} onReject={handleReject} pendingId={pendingId} />
        </OperationsSection>
        <OperationsSection id="trainer-dashboard-classes" title="Clase viitoare"
          action={<OperationsLink to="/trainer/classes">Vezi clasele</OperationsLink>}>
          {upcomingClasses.length ? <ul className="ops-list">{upcomingClasses.map(group => <li className="ops-row" key={group.id}>
            <div><strong>{group.tip}</strong><p className="ops-muted">{group.date} · {group.ora}</p></div>
            <span className="badge badge-full">Locuri ocupate: {group.locuri}</span>
          </li>)}</ul> : <EmptyState>Nu există clase viitoare.</EmptyState>}
        </OperationsSection>
      </div>
    </>}
  </div>
}

export default TrainerDashboard
