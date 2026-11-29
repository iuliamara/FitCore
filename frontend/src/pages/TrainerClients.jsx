import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useCallback } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function TrainerClients() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const load = useCallback(async signal => {
    const [pending, active] = await Promise.all([api.get('/colaborari/trainer/'+account.id+'/pending', { signal }), api.get('/colaborari/trainer/'+account.id+'/accepted', { signal })])
    return { pendingRequests: pending.data || [], activeClients: active.data || [] }
  }, [account.id])
  const { data, loading, error: loadError, reload, updateData } = useAsyncResource(load, { pendingRequests: [], activeClients: [] })
  const { pendingRequests, activeClients } = data
  const handleAccept = async id => {
    clearFeedback()
    try { await api.put('/colaborari/'+id+'/accept'); await reload(); showSuccess('Cererea a fost acceptată.') }
    catch (error) { showError(businessErrorMessage(error, 'Cererea nu a putut fi acceptată.')) }
  }
  const handleReject = async id => {
    clearFeedback()
    try {
      await api.put('/colaborari/'+id+'/reject')
      updateData(previous => ({ ...previous, pendingRequests: previous.pendingRequests.filter(request => request.id !== id) }))
      showSuccess('Cererea a fost respinsă.')
    } catch (error) { showError(businessErrorMessage(error, 'Cererea nu a putut fi respinsă.')) }
  }
  const getInitials = (name) => {
    if (!name) return '??'
    return name.split(' ').map(n => n[0]).join('').toUpperCase().slice(0, 2)
  }

  if (loadError) return <ErrorState error={loadError} onRetry={reload} />
  if (loading) return <LoadingState />

  return (
    <>
      <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
        <div className="page-header">
          <h2>Clienții mei</h2>
          <p className="subtitle">Gestionează colaborările active și solicitările.</p>
        </div>

        {/* Solicitari pending */}
        {pendingRequests.length > 0 && (
          <div className="card">
            <div className="card-header">
              <h3>Solicitări noi</h3>
              <span className="badge badge-pending">{pendingRequests.length} în așteptare</span>
            </div>
            {pendingRequests.map(request => (
              <div className="trainer-row" key={request.id}>
                <div className="trainer-avatar">{getInitials(request.clientName)}</div>
                <div className="trainer-info">
                  <div className="trainer-name">{request.clientName}</div>
                  <div className="trainer-spec">Obiectiv: {request.clientGoal || 'Nesetat'}</div>
                </div>
                <button
                  className="btn-primary"
                  style={{ padding: '6px 14px', fontSize: '13px', marginRight: '8px' }}
                  onClick={() => handleAccept(request.id)}
                >
                  Acceptă
                </button>
                <button
                  className="btn-danger-sm"
                  onClick={() => handleReject(request.id)}
                >
                  Refuză
                </button>
              </div>
            ))}
          </div>
        )}

        {/* Clienti activi */}
        <div className="card">
          <div className="card-header">
            <h3>Clienți activi ({activeClients.length})</h3>
          </div>
          {activeClients.length === 0 ? (
            <EmptyState>Nu ai clienți activi momentan.</EmptyState>
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Client</th>
                  <th>Obiectiv</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {activeClients.map(client => (
                  <tr key={client.id}>
                    <td>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                        <div className="trainer-avatar" style={{ width: '30px', height: '30px', fontSize: '11px' }}>
                          {getInitials(client.clientName)}
                        </div>
                        {client.clientName}
                      </div>
                    </td>
                    <td style={{ color: '#888', fontSize: '13px' }}>{client.clientGoal || 'Nesetat'}</td>
                    <td><button className="btn-secondary">Detalii</button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

      </>
  )
}

export default TrainerClients
