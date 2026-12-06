import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

const DAY_NAMES = ['Dum', 'Lun', 'Mar', 'Mie', 'Joi', 'Vin', 'Sâm']
const DAY_NAMES_FULL = ['Duminică', 'Luni', 'Marți', 'Miercuri', 'Joi', 'Vineri', 'Sâmbătă']
const MONTHS = ['Ian', 'Feb', 'Mar', 'Apr', 'Mai', 'Iun', 'Iul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

function getMonday(date) {
  const d = new Date(date)
  const day = d.getDay()
  const diff = d.getDate() - day + (day === 0 ? -6 : 1)
  d.setDate(diff)
  d.setHours(12, 0, 0, 0)
  return d
}

function formatDate(date) {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function getWeekDays(monday) {
  return Array.from({ length: 7 }, (_, i) => {
    const d = new Date(monday)
    d.setDate(monday.getDate() + i)
    d.setHours(12, 0, 0, 0)
    return d
  })
}

function Schedule() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const today = new Date(); today.setHours(12, 0, 0, 0)
  const [weekStart, setWeekStart] = useState(() => getMonday(today))
  const [selectedDate, setSelectedDate] = useState(() => formatDate(today))
  const [loadingId, setLoadingId] = useState(null)
  const load = useCallback(async signal => {
    const [classes, bookings] = await Promise.all([api.get('/clase', { signal }), api.get('/rezervari/user/'+account.id, { signal })])
    return { allClasses: classes.data, bookedIds: bookings.data.map(booking => booking.clasa.id) }
  }, [account.id])
  const { data, loading, error: loadError, reload, updateData } = useAsyncResource(load, { allClasses: [], bookedIds: [] })
  const { allClasses, bookedIds } = data
  const handleReserve = async cls => {
    if (loadingId !== null) return
    setLoadingId(cls.id); clearFeedback()
    try {
      const { data: reservation } = await api.post('/rezervari', { clasaId: cls.id })
      const reservedClass = reservation.clasa
      updateData(previous => ({
        ...previous,
        allClasses: previous.allClasses.map(item => item.id === reservedClass.id ? reservedClass : item),
        bookedIds: [...previous.bookedIds, reservedClass.id],
      }))
      showSuccess(`Rezervare confirmată la ${cls.tip} — ${new Date(cls.dataOra).toLocaleTimeString('ro-RO', { hour: '2-digit', minute: '2-digit' })}!`)
    } catch (error) { showError(businessErrorMessage(error, 'Eroare la rezervare. Încearcă din nou.')) }
    finally { setLoadingId(null) }
  }
  const weekDays = getWeekDays(weekStart)
  const classesForDate = allClasses.filter(c => {
    const classDate = new Date(c.dataOra)
    return classDate.toISOString().slice(0, 10) === selectedDate
  })
  const weekEnd = weekDays[6]

  const prevWeek = () => {
    const d = new Date(weekStart)
    d.setDate(d.getDate() - 7)
    setWeekStart(d)
  }

  const nextWeek = () => {
    const d = new Date(weekStart)
    d.setDate(d.getDate() + 7)
    setWeekStart(d)
  }
  if (loadError) return <ErrorState error={loadError} onRetry={reload} />

  return (
    <>
        <div className="page-header">
          <h2>Program clase</h2>
          <p className="subtitle">Selectează o zi pentru a vedea clasele disponibile.</p>
        </div>

        <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>

        {/* Navigator săptămânal */}
        <div className="card" style={{ marginBottom: '16px' }}>
          <div className="week-nav">
            <button className="week-arrow" onClick={prevWeek}>←</button>
            <span className="week-label">
              {weekDays[0].getDate()} {MONTHS[weekDays[0].getMonth()]} — {weekEnd.getDate()} {MONTHS[weekEnd.getMonth()]} {weekEnd.getFullYear()}
            </span>
            <button className="week-arrow" onClick={nextWeek}>→</button>
          </div>

          <div className="week-days">
            {weekDays.map(day => {
              const dateStr = formatDate(day)
              const isSelected = dateStr === selectedDate
              const isToday = formatDate(day) === formatDate(today)
              const hasClasses = allClasses.some(c => {
                const classDate = new Date(c.dataOra)
                return classDate.toISOString().slice(0, 10) === dateStr
              })

              return (
                <div
                  key={dateStr}
                  className={`week-day ${isSelected ? 'week-day-selected' : ''} ${isToday ? 'week-day-today' : ''}`}
                  onClick={() => setSelectedDate(dateStr)}
                >
                  <div className="week-day-name">{DAY_NAMES[day.getDay()]}</div>
                  <div className="week-day-num">{day.getDate()}</div>
                  {hasClasses && <div className="week-day-dot"></div>}
                </div>
              )
            })}
          </div>
        </div>

        {/* Lista de clase pentru ziua selectată */}
        <div className="card">
          <div className="card-header">
            <h3>
              {DAY_NAMES_FULL[new Date(selectedDate + 'T12:00:00').getDay()]},{' '}
              {new Date(selectedDate + 'T12:00:00').getDate()}{' '}
              {MONTHS[new Date(selectedDate + 'T12:00:00').getMonth()]}
            </h3>
          </div>

          {loading ? (
            <LoadingState>Se încarcă...</LoadingState>
          ) : classesForDate.length === 0 ? (
            <EmptyState>Nu există clase programate în această zi.</EmptyState>
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Oră</th>
                  <th>Clasă</th>
                  <th>Locuri</th>
                  <th>Status</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {classesForDate.map(cls => {
                  const isBooked = bookedIds.includes(cls.id)
                  const isFull = cls.locuriDisponibile === 0
                  const isLoading = loadingId === cls.id

                  return (
                    <tr key={cls.id}>
                      <td>{new Date(cls.dataOra).toLocaleTimeString('ro-RO', { hour: '2-digit', minute: '2-digit' })}</td>
                      <td style={{ fontWeight: '500' }}>{cls.tip}</td>
                      <td>{cls.locuriDisponibile}/{cls.capacitateMaxima}</td>
                      <td>
                        {isFull
                          ? <span className="badge badge-expired">Complet</span>
                          : isBooked
                          ? <span className="badge badge-active">Rezervat</span>
                          : <span className="badge badge-active">Locuri libere</span>
                        }
                      </td>
                      <td>
                        {isBooked ? (
                          <button className="btn-reserve" style={{ width: 'auto', padding: '5px 14px', background: '#ccc', cursor: 'default' }} disabled>
                            Rezervat ✓
                          </button>
                        ) : isFull ? (
                          <button className="btn-reserve" style={{ width: 'auto', padding: '5px 14px', background: '#ccc', cursor: 'default' }} disabled>
                            Complet
                          </button>
                        ) : (
                          <button
                            className="btn-reserve"
                            style={{ width: 'auto', padding: '5px 14px', opacity: isLoading ? 0.7 : 1 }}
                            onClick={() => handleReserve(cls)}
                            disabled={loadingId !== null}
                          >
                            {isLoading ? '...' : 'Rezervă'}
                          </button>
                        )}
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          )}
        </div>
      </>
  )
}

export default Schedule
