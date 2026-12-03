import { useCallback, useState } from 'react'
import api, { businessErrorMessage } from '../../api'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { formatMembershipTime } from '../utils/membership'

export default function AdminStripeMapping() {
  const load = useCallback(async signal => (await api.get('/billing/catalog', { signal })).data, [])
  const { data, error, reload } = useAsyncResource(load, null)
  const [form, setForm] = useState({ offerId: '', productId: '', priceId: '', interval: 'day', intervalCount: '30' })
  const [notice, setNotice] = useState('')
  const [pending, setPending] = useState(false)
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (!data?.enabled) return null
  const change = (key, value) => setForm(previous => ({ ...previous, [key]: value }))
  const submit = async event => {
    event.preventDefault(); setNotice(''); setPending(true)
    try {
      await api.post('/billing/offers/' + form.offerId + '/mapping', { productId: form.productId, priceId: form.priceId, interval: form.interval, intervalCount: Number(form.intervalCount) })
      await reload(); setNotice('Asocierea a fost verificată în Stripe sandbox.')
    } catch (error) { setNotice(businessErrorMessage(error, 'Asocierea nu corespunde ofertei sau resursa Stripe nu este disponibilă.')) }
    finally { setPending(false) }
  }
  return <div className="card">
    <h3>Stripe sandbox — asocieri recurente</h3>
    <p>Asociază explicit zile sau săptămâni cu aceeași durată locală. Nu sunt convertite automat în luni sau ani. Modificarea condițiilor ofertei necesită reverificare.</p>
    <ul>{data.offers.map(item => <li key={item.offerId}>
      Oferta #{item.offerId}: {item.ready ? 'Configurată pentru Checkout' : item.priceId ? 'Asociere existentă — necesită reverificare' : 'Necesită asociere sau reverificare'}
      {item.priceId && <p>Product: {item.productId}; Price: {item.priceId}. Recurent la {item.intervalCount} {item.interval === 'day' ? 'zile' : 'săptămâni'}.</p>}
      {item.verifiedAt && <p>Ultima verificare: {formatMembershipTime(item.verifiedAt)}</p>}
    </li>)}</ul>
    <InlineAlert tone="info">{notice}</InlineAlert>
    <form className="form-grid" onSubmit={submit}>
      {[['offerId','ID ofertă'],['productId','Stripe Product ID'],['priceId','Stripe Price ID']].map(([key,label]) =>
        <div className="form-group" key={key}><label htmlFor={'stripe-' + key}>{label}</label><input id={'stripe-' + key} required value={form[key]} onChange={event => change(key,event.target.value)} /></div>)}
      <div className="form-group"><label htmlFor="stripe-interval">Interval</label><select id="stripe-interval" value={form.interval} onChange={event => change('interval',event.target.value)}><option value="day">Zile</option><option value="week">Săptămâni</option></select></div>
      <div className="form-group"><label htmlFor="stripe-count">Număr intervale</label><input id="stripe-count" type="number" min="1" max="365" required value={form.intervalCount} onChange={event => change('intervalCount',event.target.value)} /></div>
      <button className="btn-primary" disabled={pending}>Verifică asocierea</button>
    </form>
  </div>
}
