import { CalendarDays, ChevronLeft, ChevronRight } from 'lucide-react'
import { LoadingState, EmptyState, InlineAlert } from '../components/feedback/Feedback'
import { MemberActionError, MemberErrorState } from '../components/member/MemberFeedback'
import { ClassCard, MemberHeader } from '../components/member/MemberUI'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useResourceEvents } from '../hooks/useResourceEvents'
import { useFeedback } from '../hooks/useFeedback'
import api from '../../api'

const weekdays = new Intl.DateTimeFormat('ro-RO', { weekday: 'short' })
const fullDate = new Intl.DateTimeFormat('ro-RO', { dateStyle: 'full' })
const weekRange = new Intl.DateTimeFormat('ro-RO', { day: 'numeric', month: 'short', year: 'numeric' })
const time = new Intl.DateTimeFormat('ro-RO', { hour: '2-digit', minute: '2-digit' })

function offsetDay(date, days) {
  const result = new Date(date)
  result.setDate(result.getDate() + days)
  return result
}

function dateKey(date) {
  return [date.getFullYear(), date.getMonth() + 1, date.getDate()].join('-')
}

export default function Schedule() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const [selectedDay, setSelectedDay] = useState(() => new Date())
  const [loadingId, setLoadingId] = useState(null)
  const load = useCallback(async signal => {
    const [classes, bookings] = await Promise.all([api.get('/clase', { signal }), api.get('/rezervari/user/' + account.id, { signal })])
    return { allClasses: classes.data, bookedIds: bookings.data.map(booking => booking.clasa.id) }
  }, [account.id])
  const { data, loading, error: loadError, reload, refresh, updateData } = useAsyncResource(load, { allClasses: [], bookedIds: [] })
  useResourceEvents(refresh, 'classes-changed')
  const { allClasses, bookedIds } = data
  const handleReserve = async cls => {
    if (loadingId !== null) return
    setLoadingId(cls.id)
    clearFeedback()
    try {
      const { data: reservation } = await api.post('/rezervari', { clasaId: cls.id })
      const reservedClass = reservation.clasa
      updateData(previous => ({
        ...previous,
        allClasses: previous.allClasses.map(item => item.id === reservedClass.id ? reservedClass : item),
        bookedIds: previous.bookedIds.includes(reservedClass.id) ? previous.bookedIds : [...previous.bookedIds, reservedClass.id],
      }))
      // An SSE refresh can finish before this mutation response arrives. Reconcile its snapshot.
      refresh()
      showSuccess('Rezervare confirmată la ' + cls.tip + ' - ' + time.format(new Date(cls.dataOra)) + '!')
    } catch (error) { showError(<MemberActionError error={error} fallback="Eroare la rezervare. Încearcă din nou." />) }
    finally { setLoadingId(null) }
  }

  const todayKey = dateKey(new Date())
  const selectedKey = dateKey(selectedDay)
  const weekStart = offsetDay(selectedDay, -((selectedDay.getDay() + 6) % 7))
  const days = Array.from({ length: 7 }, (_, index) => offsetDay(weekStart, index))
  const daysWithClasses = new Set(allClasses.map(group => dateKey(new Date(group.dataOra))))
  const classesForDay = allClasses.filter(group => dateKey(new Date(group.dataOra)) === selectedKey)
    .sort((a, b) => Date.parse(a.dataOra) - Date.parse(b.dataOra))

  return <div className="member-page">
    <MemberHeader icon={CalendarDays} title="Program clase" description="Alege o zi, verifică locurile și rezervă clasa dorită." />
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    <div className="member-panel member-week">
      <div className="member-week-heading">
        <button type="button" className="icon-button" aria-label="Săptămâna anterioară" onClick={() => setSelectedDay(day => offsetDay(day, -7))}>
          <ChevronLeft size={20} aria-hidden="true" />
        </button>
        <p>{weekRange.formatRange(days[0], days[6])}</p>
        <button type="button" className="icon-button" aria-label="Săptămâna următoare" onClick={() => setSelectedDay(day => offsetDay(day, 7))}>
          <ChevronRight size={20} aria-hidden="true" />
        </button>
      </div>
      <div className="member-week-days" role="group" aria-label="Zilele săptămânii">
        {days.map(day => {
          const key = dateKey(day)
          return <button key={key} type="button" className="member-day"
            aria-label={fullDate.format(day) + (daysWithClasses.has(key) ? ', clase programate' : '')}
            aria-pressed={key === selectedKey} aria-current={key === todayKey ? 'date' : undefined}
            data-has-classes={daysWithClasses.has(key)} onClick={() => setSelectedDay(day)}>
            <span>{weekdays.format(day)}</span><strong>{day.getDate()}</strong>
          </button>
        })}
      </div>
    </div>

    <section className="member-section" aria-labelledby="schedule-day-title">
      <h3 id="schedule-day-title" aria-live="polite">{fullDate.format(selectedDay)}</h3>
      {loadError ? <MemberErrorState error={loadError} onRetry={reload} /> : loading ? <LoadingState /> : classesForDay.length === 0
        ? <div className="member-panel member-empty"><EmptyState>Nu există clase programate în această zi.</EmptyState></div>
        : <div className="member-card-grid">{classesForDay.map(group => {
          const booked = bookedIds.includes(group.id)
          const full = group.locuriDisponibile === 0
          const status = full ? 'Complet' : booked ? 'Rezervat' : 'Locuri libere'
          return <ClassCard key={group.id} group={group} showDate={false}
            status={<span className={full ? 'badge badge-expired' : 'badge badge-active'}>{status}</span>}>
            <button type="button" className={booked || full ? 'btn-secondary member-action' : 'btn-primary member-action'}
              disabled={booked || full || loadingId !== null} onClick={() => handleReserve(group)}>
              {booked ? 'Rezervat ✓' : full ? 'Complet' : loadingId === group.id ? 'Se rezervă…' : 'Rezervă'}
            </button>
          </ClassCard>
        })}</div>}
    </section>
  </div>
}
