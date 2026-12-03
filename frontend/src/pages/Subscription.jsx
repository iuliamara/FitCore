import { useCallback, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { openHostedCheckout } from '../billing/checkoutNavigation'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useFeedback } from '../hooks/useFeedback'
import { entitlementLabels, validityLabels, formatMoney, formatMembershipTime } from '../utils/membership'
import api, { businessErrorMessage } from '../../api'

function Benefits({ codes = [] }) {
  return <ul>{codes.map(code => <li key={code}>{entitlementLabels[code]}</li>)}</ul>
}
function HistoricalTerms({ membership }) {
  return <>{membership.sursa === 'VERIFIED_BILLING' ? <p>Condițiile perioadei: {formatMoney(membership.tip.pretBani, membership.tip.moneda)}. Plată inițială confirmată în Stripe sandbox. Nu reprezintă încasări reale.</p> : membership.termeni === 'LEGACY_ESTIMATE'
    ? <p>Condiții istorice estimate din oferta disponibilă la migrare; prețul achiziției nu a fost înregistrat.</p>
    : <p>Condiții păstrate pentru această perioadă: {formatMoney(membership.tip.pretBani, membership.tip.moneda)}.
      {' '}Simulare locală; nu reprezintă o plată.</p>}</>
}

export default function Subscription() {
  const navigate = useNavigate()
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const [pending, setPending] = useState(false)
  const load = useCallback(async signal => {
    const [offers, current, history, eligibility, billing] = await Promise.all([
      api.get('/abonamente/tipuri', { signal }),
      api.get('/abonamente/client/' + account.id + '/activ', { signal }),
      api.get('/abonamente/client/' + account.id + '/istoric', { signal }),
      api.get('/abonamente/client/' + account.id + '/eligibilitate', { signal }),
      api.get('/billing/catalog', { signal }),
    ])
    return { offers: offers.data, current: current.status === 204 ? null : current.data, history: history.data, eligibility: eligibility.data, billing: billing.data }
  }, [account.id])
  const { data, loading, error, reload } = useAsyncResource(load, { offers: [], current: null, history: [], eligibility: {} })
  const { offers, current, history, eligibility, billing } = data
  const purchase = async offerId => {
    clearFeedback(); setPending(true)
    try {
      const { data: attempt } = await api.post('/billing/checkout', { offerId })
      if (attempt.checkoutUrl) openHostedCheckout(attempt.checkoutUrl)
      else navigate('/member/checkout?attempt=' + encodeURIComponent(attempt.attemptId))
    } catch (error) { showError(businessErrorMessage(error, 'Checkout nu a putut fi deschis. Reîncearcă aceeași achiziție.')) }
    finally { setPending(false) }
  }
  const simulate = async (action, payload) => {
    clearFeedback(); setPending(true)
    try {
      await api.post('/abonamente/local/' + action, payload)
      await reload()
      showSuccess(action === 'renew' ? 'Reînnoire simulată: perioada viitoare a fost creată. Nu s-a efectuat o plată.'
        : action === 'end' ? 'Perioada a fost încheiată în simularea locală.'
        : 'Abonamentul a fost activat în simularea locală. Nu s-a efectuat o plată.')
    } catch (failure) { showError(businessErrorMessage(failure, 'Simularea nu a putut fi finalizată.')) }
    finally { setPending(false) }
  }
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (loading) return <LoadingState>Se încarcă abonamentele...</LoadingState>
  const hasSuccessor = current && history.some(item => item.predecessorId === current.id)
  return <>
    <div className="page-header"><h2>Abonamentul meu</h2><p className="subtitle">Perioade de acces, beneficii și oferte disponibile.</p></div>
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    <div className="card">
      <div className="card-header"><h3>Plan curent</h3><span className={current ? 'badge badge-active' : 'badge badge-expired'}>{current ? 'Activ' : 'Inactiv'}</span></div>
      {current ? <>
        <h3>{current.tip.denumire}</h3>
        <p>Început: {formatMembershipTime(current.dataActivare)}</p>
        <p>Expirare exclusivă: {formatMembershipTime(current.dataExpirare)}</p>
        <p>Acces rămas: {Math.max(0, Math.ceil((Date.parse(current.dataExpirare) - Date.parse(eligibility.evaluatedAt)) / 86400000))} zile (aproximativ).</p>
        <Benefits codes={current.tip.entitlements} />
        <HistoricalTerms membership={current} />
        {eligibility.localSimulationEnabled && !billing?.enabled && <div className="membership-actions">
          <button className="btn-secondary" disabled={pending || hasSuccessor} onClick={() => simulate('renew', { membershipId: current.id })}>Simulează reînnoirea</button>
          <button className="btn-secondary" disabled={pending || hasSuccessor} onClick={() => simulate('end', { membershipId: current.id })}>Simulează încheierea</button>
        </div>}
      </> : <EmptyState>{eligibility.reason === 'MEMBERSHIP_EXPIRED' ? 'Abonamentul a expirat. Beneficiile restricționate nu mai sunt disponibile.'
        : eligibility.reason === 'MEMBERSHIP_NOT_STARTED' ? 'Abonamentul este programat pentru o perioadă viitoare.'
        : 'Nu ai un abonament activ.'}</EmptyState>}
    </div>
    <div className="card">
      <div className="card-header"><h3>Oferte disponibile</h3></div>
      {billing?.enabled && <InlineAlert tone="info">Stripe sandbox: abonament recurent, cu plăți de test. Fără bani reali. Reînnoirile și anularea completă nu sunt încă implementate.</InlineAlert>}
      {billing?.pending && <Link className="btn-secondary" to={'/member/checkout?attempt=' + billing.pending.attemptId}>Status achiziție în curs</Link>}
      {!billing?.enabled && <InlineAlert tone="info">{eligibility.localSimulationEnabled
        ? 'Mod demonstrativ local: activarea, schimbarea și reînnoirea sunt simulate, fără plăți sau facturare automată.'
        : 'Achiziția cu plată nu este încă disponibilă. Activarea gratuită este dezactivată.'}</InlineAlert>}
      {offers.filter(offer => offer.disponibil).length === 0 ? <EmptyState>Nu există oferte disponibile momentan.</EmptyState>
        : <div className="plans-grid">{offers.filter(offer => offer.disponibil).map(offer => <div className="plan-card" key={offer.id}>
          <h3>{offer.denumire}</h3><div className="plan-price">{formatMoney(offer.pretBani, offer.moneda)}</div>
          <p>{offer.durataZile} zile</p><p>{offer.beneficii}</p><Benefits codes={offer.entitlements} />
          {billing?.enabled && (() => {
            const mapping = billing.offers.find(item => item.offerId === offer.id)
            return mapping?.ready ? <><p>Recurent: la fiecare {mapping.intervalCount} {mapping.interval === 'day' ? 'zile' : 'săptămâni'}.</p>
              {!current && <button className="btn-primary" disabled={pending || Boolean(billing.pending)} onClick={() => purchase(offer.id)}>Continuă în Stripe Checkout — test</button>}</>
              : <p>Oferta nu este configurată pentru Stripe Checkout.</p>
          })()}
          {current?.tip.id === offer.id ? <span className="badge badge-active">Plan curent</span>
            : eligibility.localSimulationEnabled && !billing?.enabled && <button className="btn-primary" disabled={pending || hasSuccessor}
              onClick={() => simulate(current ? 'replace' : 'acquire', current ? { membershipId: current.id, tipId: offer.id } : { tipId: offer.id })}>
              {current ? 'Simulează schimbarea' : 'Simulează activarea'}
            </button>}
        </div>)}</div>}
    </div>
    <div className="card">
      <div className="card-header"><h3>Istoric abonamente</h3></div>
      {history.length === 0 ? <EmptyState>Nu există abonamente în istoric.</EmptyState> : <div className="table-scroll"><table className="table">
        <thead><tr><th>Plan</th><th>Stare</th><th>Perioadă (UTC)</th><th>Condiții</th></tr></thead>
        <tbody>{history.map(item => <tr key={item.id}><td>{item.tip.denumire}<Benefits codes={item.tip.entitlements} /></td>
          <td>{validityLabels[item.validitate]}</td><td>{formatMembershipTime(item.dataActivare)} — {formatMembershipTime(item.dataExpirare)}
            {item.incheiatLa && <p>{item.sursa === 'LEGACY' ? 'Încheiat cel târziu: ' : 'Încheiat efectiv: '}{formatMembershipTime(item.incheiatLa)}</p>}</td>
          <td><HistoricalTerms membership={item} /></td></tr>)}</tbody>
      </table></div>}
    </div>
  </>
}
