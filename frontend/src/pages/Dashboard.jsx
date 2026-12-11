import { Activity, ArrowRight, CalendarDays, CreditCard, Dumbbell, Target, Weight } from 'lucide-react'
import { domAnimation, LazyMotion, MotionConfig, m as Motion } from 'motion/react'
import { Link } from 'react-router'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { BookingCards, IconTile, MemberHeader } from '../components/member/MemberUI'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useResourceEvents } from '../hooks/useResourceEvents'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

const goalLabels = {
  tonifiere: 'Tonifiere musculară',
  slabire: 'Slăbire',
  masa: 'Creștere masă musculară',
  conditie: 'Îmbunătățire condiție fizică',
}

const quickActions = [
  { to: '/member/membership', label: 'Gestionează abonamentul', icon: CreditCard },
  { to: '/member/workout', label: 'Vezi planul de antrenament', icon: Dumbbell },
  { to: '/member/bookings', label: 'Vezi toate rezervările', icon: CalendarDays },
]

export default function Dashboard() {
  const { account: user } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const [pendingId, setPendingId] = useState(null)

  const load = useCallback(async signal => {
    const response = await api.get('/rezervari/user/' + user.id, { signal })
    const today = new Date()
    today.setHours(0, 0, 0, 0)
    return (response.data || []).filter(booking => booking.clasa && new Date(booking.clasa.dataOra) >= today)
  }, [user.id])
  const { data: upcomingBookings, loading, error: loadError, reload, refresh } = useAsyncResource(load, [])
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

  return <div className="member-page">
    <MemberHeader icon={Activity} title={'Bun venit, ' + (user?.nume || 'utilizator') + '!'} className="member-dashboard-hero">
      <Link className="btn-primary member-action" to="/member/classes">Rezervă o clasă <ArrowRight size={17} aria-hidden="true" /></Link>
    </MemberHeader>

    <section className="member-section" aria-labelledby="member-quick-actions">
      <h3 id="member-quick-actions">Acces rapid</h3>
      <LazyMotion features={domAnimation} strict><MotionConfig reducedMotion="user">
        <div className="member-card-grid member-quick-grid">{quickActions.map(action =>
          <Motion.div key={action.to} whileHover={{ y: -3 }} transition={{ duration: 0.18 }}>
            <Link className="member-panel member-quick-link" to={action.to}>
              <IconTile icon={action.icon} /><span>{action.label}</span><ArrowRight size={18} aria-hidden="true" />
            </Link>
          </Motion.div>)}</div>
      </MotionConfig></LazyMotion>
    </section>

    <dl className="member-card-grid member-metrics">
      <div className="member-panel member-metric"><IconTile icon={CalendarDays} /><div>
        <dt>Rezervări viitoare</dt><dd>{loading || loadError ? '—' : upcomingBookings.length}</dd>
      </div></div>
      <div className="member-panel member-metric"><IconTile icon={Target} /><div>
        <dt>Obiectiv curent</dt><dd>{goalLabels[user.obiectiv] || user.obiectiv || 'Nesetat'}</dd>
      </div></div>
      <div className="member-panel member-metric"><IconTile icon={Weight} /><div>
        <dt>Greutate actuală</dt><dd>{user.greutate > 0 ? user.greutate + ' kg' : <Link to="/member/profile">Completează profilul</Link>}</dd>
      </div></div>
    </dl>

    <section className="member-section" aria-labelledby="member-upcoming">
      <h3 id="member-upcoming">Rezervări viitoare</h3>
      <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
      {loadError ? <ErrorState error={loadError} onRetry={reload} /> : loading ? <LoadingState /> : upcomingBookings.length
        ? <BookingCards bookings={upcomingBookings} onCancel={handleCancel} pendingId={pendingId} />
        : <div className="member-panel member-empty"><EmptyState>Nu ai rezervări active momentan.</EmptyState></div>}
    </section>
  </div>
}
