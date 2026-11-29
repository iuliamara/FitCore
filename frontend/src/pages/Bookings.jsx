import { Link } from 'react-router'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useCallback } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function Bookings() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const load = useCallback(async signal => (await api.get('/rezervari/user/'+account.id, { signal })).data, [account.id])
  const { data: activeBookings, loading, error: loadError, reload, updateData } = useAsyncResource(load, [])
  const handleCancel = async id => {
    clearFeedback()
    try {
      await api.delete('/rezervari/'+id)
      updateData(bookings => bookings.filter(booking => booking.id !== id))
      showSuccess('Rezervarea a fost anulată.')
    } catch (error) { showError(businessErrorMessage(error, 'Rezervarea nu a putut fi anulată.')) }
  }
  const today = new Date()
  today.setHours(0, 0, 0, 0)

  const upcoming = activeBookings.filter(b => new Date(b.clasa.dataOra) >= today)
  const past = activeBookings.filter(b => new Date(b.clasa.dataOra) < today)

  const MONTHS = ['Ian', 'Feb', 'Mar', 'Apr', 'Mai', 'Iun', 'Iul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
  const DAY_NAMES = ['Duminică', 'Luni', 'Marți', 'Miercuri', 'Joi', 'Vineri', 'Sâmbătă']

  const formatClassDate = (dateTimeStr) => {
    const d = new Date(dateTimeStr)
    return `${DAY_NAMES[d.getDay()]}, ${d.getDate()} ${MONTHS[d.getMonth()]}`
  }

  const formatTime = (dateTimeStr) => {
    const d = new Date(dateTimeStr)
    return d.toTimeString().slice(0, 5)
  }
  if (loadError) return <ErrorState error={loadError} onRetry={reload} />

  return (
    <>
      <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
        <div className="page-header">
          <h2>Rezervările mele</h2>
          <p className="subtitle">Clasele la care ești înscris.</p>
        </div>

        {/* Rezervari active */}
        <div className="card">
          <div className="card-header">
            <h3>Rezervări viitoare</h3>
            <Link className="btn-secondary" to="/member/classes">
              + Rezervă clasă nouă
            </Link>
          </div>

          {loading ? (
            <LoadingState>Se încarcă...</LoadingState>
          ) : upcoming.length === 0 ? (
            <EmptyState>Nu ai rezervări viitoare.</EmptyState>
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Clasă</th>
                  <th>Data</th>
                  <th>Oră</th>
                  <th>Status</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {upcoming.map(b => (
                  <tr key={b.id}>
                    <td><strong>{b.clasa.tip}</strong></td>
                    <td>{formatClassDate(b.clasa.dataOra)}</td>
                    <td>{formatTime(b.clasa.dataOra)}</td>
                    <td><span className="badge badge-active">Confirmat</span></td>
                    <td>
                      <button
                        className="btn-danger-sm"
                        onClick={() => handleCancel(b.id)}
                      >
                        Anulează
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

        {/* Istoric */}
        <div className="card">
          <div className="card-header">
            <h3>Istoric rezervări</h3>
          </div>
          {past.length === 0 ? (
            <EmptyState>Nu ai rezervări trecute.</EmptyState>
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Clasă</th>
                  <th>Data</th>
                  <th>Oră</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {past.map(b => (
                  <tr key={b.id}>
                    <td><strong>{b.clasa.tip}</strong></td>
                    <td>{formatClassDate(b.clasa.dataOra)}</td>
                    <td>{formatTime(b.clasa.dataOra)}</td>
                    <td><span className="badge badge-expired">Trecut</span></td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

      </>
  )
}

export default Bookings
