import { UsersRound } from 'lucide-react'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { ClientIdentity, ClientRequests, OperationsHeader, OperationsLink, OperationsSection } from '../components/operations/OperationsUI'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useResourceEvents } from '../hooks/useResourceEvents'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function TrainerClients() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const [pendingId, setPendingId] = useState(null)

  const load = useCallback(async signal => {
    const [pending, active] = await Promise.all([api.get('/colaborari/trainer/'+account.id+'/pending', { signal }), api.get('/colaborari/trainer/'+account.id+'/accepted', { signal })])
    return { pendingRequests: pending.data || [], activeClients: active.data || [] }
  }, [account.id])
  const { data, loading, error: loadError, reload, refresh, updateData } = useAsyncResource(load, { pendingRequests: [], activeClients: [] })
  useResourceEvents(refresh, 'coaching-changed')
  const { pendingRequests, activeClients } = data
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
    try {
      await api.put('/colaborari/'+id+'/reject')
      updateData(previous => ({ ...previous, pendingRequests: previous.pendingRequests.filter(request => request.id !== id) }))
      showSuccess('Cererea a fost respinsă.')
    } catch (error) { showError(businessErrorMessage(error, 'Cererea nu a putut fi respinsă.')) }
    finally { setPendingId(null) }
  }
  return <div className="ops-page">
    <OperationsHeader icon={UsersRound} title="Clienții mei" description="Consultă colaborările active și răspunde solicitărilor.">
      <OperationsLink to="/trainer/plans">Vezi planurile</OperationsLink>
    </OperationsHeader>
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    {loadError ? <ErrorState error={loadError} onRetry={reload} /> : loading ? <LoadingState /> : <div className="ops-columns">
      <OperationsSection id="trainer-client-requests" title="Solicitări noi"
        action={<span className="badge badge-pending">{pendingRequests.length} în așteptare</span>}>
        <ClientRequests requests={pendingRequests} onAccept={handleAccept} onReject={handleReject} pendingId={pendingId} />
      </OperationsSection>
      <OperationsSection id="trainer-active-clients" title={'Clienți activi (' + activeClients.length + ')'}>
        {activeClients.length ? <ul className="ops-list">{activeClients.map(client => <li className="ops-row" key={client.id}>
          <ClientIdentity name={client.clientName} goal={client.clientGoal ?? null} />
          <span className="badge badge-active">Colaborare activă</span>
        </li>)}</ul> : <EmptyState>Nu ai clienți activi momentan.</EmptyState>}
      </OperationsSection>
    </div>}
  </div>
}

export default TrainerClients
