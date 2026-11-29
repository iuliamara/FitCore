import { Link } from 'react-router'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useCallback } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

const goalLabels = {
  tonifiere: 'Tonifiere musculară',
  slabire: 'Slăbire',
  masa: 'Creștere masă musculară',
  conditie: 'Îmbunătățire condiție fizică',
}

function Dashboard() {
  const { account: user } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const load = useCallback(async signal => {
    const response = await api.get('/rezervari/user/'+user.id, { signal })
    const today = new Date(); today.setHours(0, 0, 0, 0)
    return (response.data || []).filter(booking => booking.clasa && new Date(booking.clasa.dataOra) >= today)
  }, [user.id])
  const { data: upcomingBookings, loading, error: loadError, reload, updateData } = useAsyncResource(load, [])
  const handleCancel = async id => {
    clearFeedback()
    try {
      await api.delete('/rezervari/'+id)
      updateData(bookings => bookings.filter(booking => booking.id !== id))
      showSuccess('Rezervarea a fost anulată.')
    } catch (error) { showError(businessErrorMessage(error, 'Rezervarea nu a putut fi anulată.')) }
  }
  // Funcție de formatare a datei pentru interfață
  const MONTHS = ['Ian', 'Feb', 'Mar', 'Apr', 'Mai', 'Iun', 'Iul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
  const DAY_NAMES = ['Duminică', 'Luni', 'Marți', 'Miercuri', 'Joi', 'Vineri', 'Sâmbătă']

  const formatClassDate = (dateStr) => {
    if(!dateStr) return '—'
    const d = new Date(dateStr)
    return `${DAY_NAMES[d.getDay()]}, ${d.getDate()} ${MONTHS[d.getMonth()]}`
  }
  if (loadError) return <ErrorState error={loadError} onRetry={reload} />

  return (
    <>
      <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
        {loading ? (
          <LoadingState>Se încarcă datele...</LoadingState>
        ) : (
          <>
            <div className="page-header">
              <h2>Bun venit, {user?.nume || 'utilizator'}!</h2>
              <p className="subtitle">Iată un rezumat al activității tale fitness.</p>
            </div>

            <div className="cards-grid">
              <div className="metric-card">
                <div className="metric-label">Rezervări viitoare</div>
                <div className="metric-value">{upcomingBookings.length}</div>
                <div className="metric-sub green">săptămâna aceasta</div>
              </div>
              <div className="metric-card">
                <div className="metric-label">Obiectiv curent</div>
                <div className="metric-value" style={{ fontSize: '16px', marginTop: '4px' }}>
                  {goalLabels[user?.obiectiv] || user?.obiectiv || 'Nesetat'}
                </div>
              </div>
              <div className="metric-card">
                <div className="metric-label">Greutate actuală</div>
                <div className="metric-value">
                  {user?.greutate > 0 ? `${user.greutate} kg` : 'Completă profilul'}
                </div>
              </div>
            </div>

            <div className="card">
              <div className="card-header">
                <h3>Rezervările tale recente</h3>
                <Link className="btn-secondary" to="/member/classes">
                  Vezi tot programul
                </Link>
              </div>

              {upcomingBookings.length === 0 ? (
                <EmptyState>
                  <p>Nu ai rezervări active momentan.</p>
                  <Link className="btn-primary" to="/member/classes">
                    Rezervă o clasă
                  </Link>
                </EmptyState>
              ) : (
                <table className="table">
                  <thead>
                    <tr>
                      <th>Clasă</th>
                      <th>Data</th>
                      <th>Oră</th>
                      <th>Acțiuni</th>
                    </tr>
                  </thead>
                  <tbody>
                    {upcomingBookings.map(b => (
                      <tr key={b.id}>
                        <td><strong>{b.clasa?.tip || 'Clasă'}</strong></td>
                        <td>{formatClassDate(b.clasa?.dataOra)}</td>
                        <td>{b.clasa?.dataOra ? new Date(b.clasa.dataOra).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : '—'}</td>
                        <td>
                          <button className="btn-danger-sm" onClick={() => handleCancel(b.id)}>
                            Anulează
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>
          </>
        )}
      </>
  )
}

export default Dashboard
