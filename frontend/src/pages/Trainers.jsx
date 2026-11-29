import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useCallback } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function Trainers() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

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
    clearFeedback()
    try {
      await api.post('/colaborari/solicita', { trainerId: trainer.id })
      const pending = await api.get('/colaborari/client/'+account.id+'/pending-trainers')
      updateData(previous => ({ ...previous, pendingTrainerIds: pending.data || [] }))
      showSuccess(`Cerere trimisă cu succes către ${trainer.nume}!`)
    } catch (error) { showError(businessErrorMessage(error, 'Cererea nu a putut fi trimisă.')) }
  }
  const getInitials = (name) => {
    if (!name) return '??'
    return name.split(' ').map(n => n[0]).join('').toUpperCase().slice(0, 2)
  }
  if (loadError) return <ErrorState error={loadError} onRetry={reload} />

  return (
    <>
        <div className="page-header">
          <h2>Echipa de antrenori</h2>
          <p className="subtitle">Solicită un antrenor personal pentru îndrumare dedicată.</p>
        </div>

        {loading ? (
          <LoadingState>Se încarcă antrenorii...</LoadingState>
        ) : (
          <>
            <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>

            {/* Secțiune pentru antrenorul alocat deja[cite: 17] */}
            {currentTrainer && (
              <div className="card">
                <div className="card-header">
                  <h3>Antrenorul meu</h3>
                  <span className="badge badge-active">Colaborare activă</span>
                </div>
                <div className="trainer-row">
                  <div className="trainer-avatar">
                    {getInitials(currentTrainer.numeAntrenor)}
                  </div>
                  <div className="trainer-info">
                    <div className="trainer-name">{currentTrainer.numeAntrenor}</div>
                    <div className="trainer-spec">Specializare: {currentTrainer.specializare || 'Fitness'}</div>
                  </div>
                </div>
              </div>
            )}

            {/* Lista tuturor antrenorilor din baza de date[cite: 1, 5, 17] */}
            <div className="card">
              <div className="card-header">
                <h3>Antrenori disponibili</h3>
              </div>

              {trainers.length === 0 ? (
                <EmptyState>Nu există antrenori înregistrați momentan.</EmptyState>
              ) : (
                trainers.map(trainer => {
                  const isCurrent = currentTrainer?.trainerId === trainer.id
                  const isPending = pendingTrainerIds.includes(trainer.id)
                  return (
                    <div className="trainer-row" key={trainer.id}>
                      <div className="trainer-avatar">{getInitials(trainer.nume)}</div>
                      <div className="trainer-info">
                        <div className="trainer-name">{trainer.nume}</div>
                        <div className="trainer-spec">{trainer.specializare || 'Antrenor personal'}</div>
                      </div>
                      {isCurrent ? (
                        <span className="badge badge-active">Antrenorul meu</span>
                      ) : isPending ? (
                        <span className="badge badge-pending">Solicitat</span>
                      ) : (
                        <button
                          className="btn-secondary"
                          onClick={() => handleRequest(trainer)}
                        >
                          Solicită
                        </button>
                      )}
                    </div>
                  )
                })
              )}
            </div>
          </>
        )}
      </>
  )
}

export default Trainers
