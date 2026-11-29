import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useCallback, useState } from 'react'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import api, { businessErrorMessage } from '../../api'

function Subscription() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()

  const [buying, setBuying] = useState(false)
  const load = useCallback(async signal => {
    const [offers, membership] = await Promise.all([
      api.get('/abonamente/tipuri', { signal }),
      api.get('/abonamente/client/'+account.id+'/activ', { signal }),
    ])
    return { subscriptionTypes: offers.data, currentSubscription: membership.status === 204 ? null : membership.data }
  }, [account.id])
  const { data, loading, error: loadError, reload, updateData } = useAsyncResource(load, { subscriptionTypes: [], currentSubscription: null })
  const { subscriptionTypes, currentSubscription } = data
  const handleBuy = async type => {
    setBuying(true); clearFeedback()
    try {
      const response = await api.post('/abonamente/activeaza', { tipId: type.id })
      updateData(previous => ({ ...previous, currentSubscription: response.data }))
      showSuccess(`Abonament ${type.denumire} activat cu succes!`)
    } catch (error) { showError(businessErrorMessage(error, 'Eroare la activarea abonamentului. Reîncearcă.')) }
    finally { setBuying(false) }
  }
  const formatDate = (dateStr) => {
    if (!dateStr) return '—'
    const d = new Date(dateStr)
    const MONTHS = ['Ian', 'Feb', 'Mar', 'Apr', 'Mai', 'Iun', 'Iul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
    return `${d.getDate()} ${MONTHS[d.getMonth()]} ${d.getFullYear()}`
  }
  if (loadError) return <ErrorState error={loadError} onRetry={reload} />

  return (
    <>
        <div className="page-header">
          <h2>Abonamentul meu</h2>
          <p className="subtitle">Gestionează planul tău de acces la sală.</p>
        </div>

        {loading ? (
          <LoadingState>Se încarcă planurile...</LoadingState>
        ) : (
          <>
            <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>

            <div className="card">
              <div className="card-header">
                <h3>Plan curent</h3>
                {currentSubscription
                  ? <span className="badge badge-active">Activ</span>
                  : <span className="badge badge-expired">Inactiv</span>}
              </div>

              {currentSubscription ? (
                <div className="current-plan">
                  <div className="plan-name">{currentSubscription.tip?.denumire || 'Abonament activ'}</div>
                  <div>
                    <div className="plan-price">{currentSubscription.tip?.pret || 'N/A'} RON</div>
                    <div className="plan-expires">Expiră la: {formatDate(currentSubscription.dataExpirare)}</div>
                  </div>
                </div>
              ) : (
                <EmptyState>Nu ai un abonament activ.</EmptyState>
              )}
            </div>

            <div className="plans-grid">
              {subscriptionTypes.map(type => {
                const isCurrent = currentSubscription?.tip?.id === type.id
                return (
                  <div className={`plan-card ${isCurrent ? 'plan-card-selected' : ''}`} key={type.id}>
                    {isCurrent && <div className="plan-current-badge">ACTIV</div>}
                    <div className="plan-card-name">{type.denumire}</div>
                    <div className="plan-card-price">{type.pret} RON</div>
                    <div className="plan-card-dur">/ {type.durataZile} zile</div>
                    <div className="plan-card-features">
                      {type.beneficii?.split(',').map((b, i) => (
                        <p key={i}>✓ {b.trim()}</p>
                      ))}
                    </div>
                    <button
                      className={isCurrent ? 'btn-primary' : 'btn-secondary'}
                      onClick={() => !isCurrent && handleBuy(type)}
                      disabled={isCurrent || buying}
                    >
                      {isCurrent ? 'Planul tău' : buying ? 'Se procesează...' : 'Selectează'}
                    </button>
                  </div>
                )
              })}
            </div>
          </>
        )}
      </>
  )
}

export default Subscription
