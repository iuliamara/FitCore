import { Link } from 'react-router'
import { LoadingState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useCallback } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function TrainerDashboard() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const load = useCallback(async signal => {
    const [stats, pending, upcoming] = await Promise.all([
      api.get('/trainer/'+account.id+'/dashboard-stats', { signal }),
      api.get('/colaborari/trainer/'+account.id+'/pending', { signal }),
      api.get('/trainer/'+account.id+'/upcoming-classes', { signal }),
    ])
    return { stats: stats.data, pendingRequests: pending.data, upcomingClasses: upcoming.data }
  }, [account.id])
  const { data, loading, error: loadError, reload } = useAsyncResource(load, { stats: {}, pendingRequests: [], upcomingClasses: [] })
  const { stats, pendingRequests, upcomingClasses } = data
  const handleAccept = async id => {
    clearFeedback()
    try { await api.put('/colaborari/'+id+'/accept'); await reload(); showSuccess('Cererea a fost acceptată.') }
    catch (error) { showError(businessErrorMessage(error, 'Cererea nu a putut fi acceptată.')) }
  }
  const handleReject = async id => {
    clearFeedback()
    try { await api.put('/colaborari/'+id+'/reject'); await reload(); showSuccess('Cererea a fost respinsă.') }
    catch (error) { showError(businessErrorMessage(error, 'Cererea nu a putut fi respinsă.')) }
  }
  if (loadError) return <ErrorState error={loadError} onRetry={reload} />
  if (loading) return <LoadingState />

  return (
    <>
      <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
        <div className="page-header">
          <h2>Bun venit, {account.nume}!</h2>
          <p className="subtitle">Rezumatul activității tale ca antrenor.</p>
        </div>

        <div className="cards-grid">
          <div className="metric-card">
            <div className="metric-label">Clienți activi</div>
            <div className="metric-value">{stats.activeClients}</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Solicitări noi</div>
            <div className="metric-value">{stats.pendingRequests}</div>
            <div className="metric-sub green">necesită răspuns</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Clase create</div>
            <div className="metric-value">{stats.classesCreated}</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Clase viitoare</div>
            <div className="metric-value">{stats.upcomingClasses}</div>
          </div>
        </div>

        {/* Solicitari noi */}
        <div className="card">
          <div className="card-header">
            <h3>Solicitări noi</h3>
            <Link className="btn-secondary" to="/trainer/clients">
              Vezi toți clienții
            </Link>
          </div>
          {pendingRequests.length === 0 ? (
            <p>Nu există solicitări noi.</p>
          ) : (
            pendingRequests.map(client => (
              <div className="trainer-row" key={client.id}>
                <div className="trainer-avatar">
                  {client.clientName.split(' ').map(n => n[0]).join('').toUpperCase()}
                </div>
                <div className="trainer-info">
                  <div className="trainer-name">{client.clientName}</div>
                  <div className="trainer-spec">Obiectiv: {client.clientGoal || 'Nespecificat'}</div>
                </div>
                <button
                  className="btn-primary"
                  style={{ padding: '6px 14px', fontSize: '13px', marginRight: '8px' }}
                  onClick={() => handleAccept(client.id)}
                >
                  Acceptă
                </button>
                <button
                  className="btn-danger-sm"
                  onClick={() => handleReject(client.id)}
                >
                  Refuză
                </button>
              </div>
            ))
          )}
        </div>

        {/* Clase viitoare */}
        <div className="card">
          <div className="card-header">
            <h3>Clase viitoare</h3>
            <Link className="btn-secondary" to="/trainer/classes">
              Vezi toate
            </Link>
          </div>
          {upcomingClasses.length === 0 ? (
            <p>Nu există clase viitoare.</p>
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Clasă</th>
                  <th>Dată</th>
                  <th>Oră</th>
                  <th>Locuri</th>
                </tr>
              </thead>
              <tbody>
                {upcomingClasses.map(clasa => (
                  <tr key={clasa.id}>
                    <td><strong>{clasa.tip}</strong></td>
                    <td>{clasa.date}</td>
                    <td>{clasa.ora}</td>
                    <td>{clasa.locuri}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

      </>
  );
}

export default TrainerDashboard
