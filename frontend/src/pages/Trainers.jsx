import { UserRoundPlus, UsersRound } from 'lucide-react'
import { LoadingState, EmptyState, InlineAlert } from '../components/feedback/Feedback'
import { MemberActionError, MemberErrorState } from '../components/member/MemberFeedback'
import { MemberHeader } from '../components/member/MemberUI'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api from '../../api'

function TrainerCard({ name, specialty, children, current }) {
  const initials = name?.trim().split(/\s+/).slice(0, 2).map(part => part[0]).join('').toLocaleUpperCase('ro')
  return <article className="member-panel member-trainer-card" data-current={current || undefined}>
    <span className="member-trainer-avatar" aria-hidden="true">{initials || <UsersRound size={23} />}</span>
    <div><h4>{name}</h4><p>{specialty || 'Antrenor personal'}</p></div>
    <div className="member-card-actions">{children}</div>
  </article>
}

function Trainers() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const [requestId, setRequestId] = useState(null)

  const load = useCallback(async signal => {
    const [trainers, current, pending] = await Promise.all([
      api.get('/utilizatori/antrenori', { signal }),
      api.get('/colaborari/activ/'+account.id, { signal }),
      api.get('/colaborari/client/'+account.id+'/pending-trainers', { signal }),
    ])
    return { trainers: trainers.data, currentTrainer: current.data || null, pendingTrainerIds: pending.data || [] }
  }, [account.id])
  const { data, loading, error: loadError, reload, updateData } = useAsyncResource(load, { trainers: [], currentTrainer: null, pendingTrainerIds: [] })
  const { trainers, currentTrainer, pendingTrainerIds } = data
  const handleRequest = async trainer => {
    setRequestId(trainer.id)
    clearFeedback()
    try {
      await api.post('/colaborari/solicita', { trainerId: trainer.id })
      const pending = await api.get('/colaborari/client/'+account.id+'/pending-trainers')
      updateData(previous => ({ ...previous, pendingTrainerIds: pending.data || [] }))
      showSuccess(`Cerere trimisă cu succes către ${trainer.nume}!`)
    } catch (error) { showError(<MemberActionError error={error} fallback="Cererea nu a putut fi trimisă." />) }
    finally { setRequestId(null) }
  }
  return <div className="member-page">
    <MemberHeader icon={UsersRound} title="Echipa de antrenori" description="Explorează specializările și solicită îndrumare personalizată." />
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    {loadError ? <MemberErrorState error={loadError} onRetry={reload} /> : loading ? <LoadingState>Se încarcă antrenorii...</LoadingState> : <>
      {currentTrainer && <section className="member-section" aria-labelledby="member-current-trainer">
        <h3 id="member-current-trainer">Antrenorul meu</h3>
        <TrainerCard name={currentTrainer.numeAntrenor} specialty={currentTrainer.specializare || 'Fitness'} current>
          <span className="badge badge-active">Colaborare activă</span>
        </TrainerCard>
      </section>}

      <section className="member-section" aria-labelledby="member-trainers">
        <h3 id="member-trainers">Antrenori disponibili</h3>
        {trainers.length === 0 ? <div className="member-panel member-empty"><EmptyState>Nu există antrenori înregistrați momentan.</EmptyState></div>
          : <div className="member-card-grid">{trainers.map(trainer => (
            <TrainerCard key={trainer.id} name={trainer.nume} specialty={trainer.specializare}>
              {currentTrainer?.trainerId === trainer.id ? <span className="badge badge-active">Antrenorul meu</span>
                : pendingTrainerIds.includes(trainer.id) ? <span className="badge badge-pending">Solicitat</span>
                  : <button type="button" className="btn-secondary member-action" disabled={requestId !== null} onClick={() => handleRequest(trainer)}>
                    <UserRoundPlus size={16} aria-hidden="true" />{requestId === trainer.id ? 'Se trimite…' : 'Solicită'}
                  </button>}
            </TrainerCard>
          ))}</div>}
      </section>
    </>}
  </div>
}

export default Trainers
