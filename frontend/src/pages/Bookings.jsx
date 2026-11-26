import { getCurrentUser } from '../../api'
import { useState, useEffect } from 'react'
import Sidebar from '../components/Sidebar'
import { getRezervari, cancelRezervare } from '../../api'

function Bookings({ onNavigate }) {
  const [activeBookings, setActiveBookings] = useState([])
  const [loading, setLoading] = useState(true)

  const fetchBookings = async () => {
    const user = getCurrentUser()
    if (!user) return

    try {
      const response = await getRezervari(user.id)
      setActiveBookings(response.data)
    } catch (error) {
      console.error('Error fetching bookings:', error)
    }
    setLoading(false)
  }

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect -- This mount loader updates state after HTTP awaits; preserve its request timing.
    fetchBookings()
  }, [])

  const handleCancel = async (bookingId) => {
    try {
      await cancelRezervare(bookingId)
      setActiveBookings(prev => prev.filter(b => b.id !== bookingId))
    } catch (error) {
      console.error('Error canceling booking:', error)
    }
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

  return (
    <div className="app-layout">

      {/* Sidebar */}
      <Sidebar onNavigate={onNavigate} active="bookings" role="client" />

      {/* Main content */}
      <div className="main-content">
        <div className="page-header">
          <h2>Rezervările mele</h2>
          <p className="subtitle">Clasele la care ești înscris.</p>
        </div>

        {/* Rezervari active */}
        <div className="card">
          <div className="card-header">
            <h3>Rezervări viitoare</h3>
            <button className="btn-secondary" onClick={() => onNavigate('schedule')}>
              + Rezervă clasă nouă
            </button>
          </div>

          {loading ? (
            <div className="empty-state">Se încarcă...</div>
          ) : upcoming.length === 0 ? (
            <div className="empty-state">Nu ai rezervări viitoare.</div>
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
            <div className="empty-state">Nu ai rezervări trecute.</div>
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

      </div>
    </div>
  )
}

export default Bookings
