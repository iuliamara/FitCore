import { ArrowRight, ClipboardList, Dumbbell } from 'lucide-react'
import { Link } from 'react-router'
import { LoadingState, EmptyState } from '../components/feedback/Feedback'
import { MemberErrorState } from '../components/member/MemberFeedback'
import { IconTile, MemberHeader } from '../components/member/MemberUI'
import { useCallback } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useResourceEvents } from '../hooks/useResourceEvents'
import api from '../../api'

function Workout() {
  const { account } = useAuth()
  const load = useCallback(async signal => {
    const response = await api.get('/plans/client/'+account.id+'/active', { signal })
    return response.data?.id ? response.data : null
  }, [account.id])
  const { data: plan, loading, error: loadError, reload, refresh } = useAsyncResource(load, null)
  useResourceEvents(refresh, 'plan-changed membership-changed')
  const genericPlans = ['Începător — Full Body', 'Cardio & Condiție Fizică', 'Forță — Intermediar']

  return <div className="member-page">
    <MemberHeader icon={Dumbbell} title="Planul meu de antrenament" description="Consultă exercițiile, seriile și repetările stabilite de antrenor." />
    <section className="member-section" aria-labelledby="member-training-plan">
      <div className="member-section-heading">
        <h3 id="member-training-plan">{plan ? 'Plan activ: ' + plan.tipPlan : 'Plan personalizat'}</h3>
        {plan && <span className="badge badge-active">Status: {plan.status}</span>}
      </div>
      {loadError ? <MemberErrorState error={loadError} onRetry={reload} /> : loading ? <LoadingState>Se încarcă planul...</LoadingState> : plan ? (
        <ol className="member-exercises">
          {plan.exercitii.map((exercise, index) => <li className="member-panel member-exercise" key={index}>
            <span className="member-exercise-number" aria-hidden="true">{String(index + 1).padStart(2, '0')}</span>
            <h4>{exercise.nume}</h4>
            <dl><div><dt>Serii</dt><dd>{exercise.serii}</dd></div><div><dt>Repetări</dt><dd>{exercise.repetari}</dd></div></dl>
          </li>)}
        </ol>
      ) : (
        <div className="member-panel member-workout-empty">
          <EmptyState>Nu ai un plan activ momentan. Cere un plan antrenorului tău sau urmărește planurile generice.</EmptyState>
          <Link className="btn-secondary member-action" to="/member/trainers">Vezi echipa de antrenori <ArrowRight size={16} aria-hidden="true" /></Link>
        </div>
      )}
    </section>
    <section className="member-section" aria-labelledby="member-general-plans">
      <h3 id="member-general-plans">Planuri generale</h3>
      <ul className="member-card-grid member-generic-plans">
        {genericPlans.map(name => <li className="member-panel" key={name}><IconTile icon={ClipboardList} />{name}</li>)}
      </ul>
    </section>
  </div>
}

export default Workout
