import { CalendarCheck, Plus } from 'lucide-react'
import { Link } from 'react-router'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { BookingCards, MemberHeader } from '../components/member/MemberUI'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useResourceEvents } from '../hooks/useResourceEvents'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

export default function Bookings() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const [pendingId, setPendingId] = useState(null)
  const load = useCallback(async signal => (await api.get('/rezervari/user/' + account.id, { signal })).data, [account.id])
  const { data: activeBookings, loading, error: loadError, reload, refresh } = useAsyncResource(load, [])
  useResourceEvents(refresh, 'classes-changed')
  const handleCancel = async id => {
    setPendingId(id)
    clearFeedback()
    try {
      await api.delete('/rezervari/' + id)
      await reload()
      showSuccess('Rezervarea a fost anulată.')
    } catch (error) { showError(businessErrorMessage(error, 'Rezervarea nu a putut fi anulată.')) }
    finally { setPendingId(null) }
  }

  const today = new Date()
  today.setHours(0, 0, 0, 0)
  const upcoming = activeBookings.filter(b => new Date(b.clasa.dataOra) >= today)
  const past = activeBookings.filter(b => new Date(b.clasa.dataOra) < today)

  return <div className="member-page">
    <MemberHeader icon={CalendarCheck} title="Rezervările mele" description="Consultă clasele confirmate și istoricul rezervărilor.">
      <Link className="btn-primary member-action" to="/member/classes"><Plus size={18} aria-hidden="true" /> Rezervă o clasă</Link>
    </MemberHeader>
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    {loadError ? <ErrorState error={loadError} onRetry={reload} /> : loading ? <LoadingState /> : <>
      <section className="member-section" aria-labelledby="bookings-upcoming">
        <h3 id="bookings-upcoming">Rezervări viitoare</h3>
        {upcoming.length ? <BookingCards bookings={upcoming} onCancel={handleCancel} pendingId={pendingId} />
          : <div className="member-panel member-empty"><EmptyState>Nu ai rezervări viitoare.</EmptyState></div>}
      </section>
      <section className="member-section" aria-labelledby="bookings-past">
        <h3 id="bookings-past">Istoric rezervări</h3>
        {past.length ? <BookingCards bookings={past} />
          : <div className="member-panel member-empty"><EmptyState>Nu ai rezervări trecute.</EmptyState></div>}
      </section>
    </>}
  </div>
}
