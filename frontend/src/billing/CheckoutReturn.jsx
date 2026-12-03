import { useCallback, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import api, { businessErrorMessage } from '../../api'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { LoadingState, ErrorState, InlineAlert } from '../components/feedback/Feedback'
import Subscription from '../pages/Subscription'
import { openHostedCheckout } from './checkoutNavigation'

const checkoutLabels = {
  CREATING: 'Checkout este în pregătire.',
  OPEN: 'Plata este în așteptare. Poți continua sesiunea existentă.',
  CONFIRMING: 'Plata și activarea abonamentului sunt în curs de verificare.',
  COMPLETED: 'Plată sandbox confirmată. Abonamentul a fost activat.',
  EXPIRED: 'Sesiunea Checkout a expirat. Nu a fost acordat acces.',
  PAYMENT_FAILED: 'Plata nu a reușit. Poți reîncerca în aceeași sesiune Checkout.',
  RECONCILIATION_REQUIRED: 'Plata necesită verificare manuală. Nu începe o altă achiziție.',
}
export default function CheckoutReturn() {
  const [params] = useSearchParams()
  const id = params.get('attempt')
  const [pending, setPending] = useState(false)
  const [failure, setFailure] = useState('')
  const load = useCallback(async signal => {
    if (!id || !/^[a-f0-9-]{36}$/.test(id)) throw new Error('Invalid attempt')
    return (await api.get('/billing/attempts/' + id, { signal })).data
  }, [id])
  const { data, loading, error, reload, updateData } = useAsyncResource(load, null)
  const refresh = async () => {
    setPending(true); setFailure('')
    try { updateData((await api.post('/billing/attempts/' + id + '/refresh')).data) }
    catch (error) { setFailure(businessErrorMessage(error, 'Statusul nu a putut fi verificat. Reîncearcă.')) }
    finally { setPending(false) }
  }
  if (loading) return <LoadingState>Se verifică achiziția...</LoadingState>
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (data.state === 'COMPLETED') return <><InlineAlert tone="success">{checkoutLabels.COMPLETED}</InlineAlert><Subscription /></>
  return <>
    <div className="page-header"><h2>Achiziție abonament — sandbox</h2></div>
    {params.get('result') === 'cancel' && <InlineAlert tone="info">Ai revenit din Checkout. Revenirea nu confirmă anularea plății; verifică statusul.</InlineAlert>}
    <InlineAlert tone="info">{checkoutLabels[data.state]}</InlineAlert>
    <InlineAlert>{failure}</InlineAlert>
    {data.checkoutUrl && <button className="btn-secondary" onClick={() => openHostedCheckout(data.checkoutUrl)}>Continuă în Stripe Checkout — test</button>}
    <button className="btn-primary" disabled={pending} onClick={refresh}>Verifică plata</button>
    <Link className="btn-secondary" to="/member/membership">Înapoi la abonament</Link>
  </>
}
