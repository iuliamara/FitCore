import { useCallback, useRef, useState } from 'react'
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
  return <>{membership.termeni === 'LEGACY_ESTIMATE'
    ? <p>Condiții istorice estimate din oferta disponibilă la migrare; prețul achiziției nu a fost înregistrat.</p>
    : <p>Condiții păstrate pentru această perioadă: {formatMoney(membership.tip.pretBani, membership.tip.moneda)}.
      {' '}Simulare locală; nu reprezintă o plată.</p>}</>
}

export default function Subscription() {
  const { account } = useAuth()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const [pending, setPending] = useState(false)
  const submissionInFlight = useRef(false)
  const load = useCallback(async signal => {
    const [offers, current, history, eligibility] = await Promise.all([
      api.get('/abonamente/tipuri', { signal }),
      api.get('/abonamente/client/' + account.id + '/activ', { signal }),
      api.get('/abonamente/client/' + account.id + '/istoric', { signal }),
      api.get('/abonamente/client/' + account.id + '/eligibilitate', { signal }),
    ])
    return { offers: offers.data, current: current.status === 204 ? null : current.data, history: history.data, eligibility: eligibility.data }
  }, [account.id])
  const { data, loading, error, reload } = useAsyncResource(load, { offers: [], current: null, history: [], eligibility: {} })
  const { offers, current, history, eligibility } = data
  const hasSuccessor = Boolean(current && history.some(item => item.predecessorId === current.id))
  const actionsDisabled = pending || hasSuccessor
  const actionDescription = hasSuccessor ? 'scheduled-renewal' : undefined
  const simulate = async (action, payload) => {
    if (submissionInFlight.current || hasSuccessor) return
    if (action === 'end' && !window.confirm('Închei acum perioada curentă de acces în simularea locală?')) return

    submissionInFlight.current = true
    setPending(true)
    try {
      clearFeedback()
      await api.post('/abonamente/local/' + action, payload)
      await reload()
      showSuccess(action === 'renew' ? 'Reînnoire simulată: perioada viitoare a fost creată. Nu s-a efectuat o plată.'
        : action === 'end' ? 'Perioada a fost încheiată în simularea locală.'
        : 'Abonamentul a fost activat în simularea locală. Nu s-a efectuat o plată.')
    } catch (failure) { showError(businessErrorMessage(failure, 'Simularea nu a putut fi finalizată.')) }
    finally {
      submissionInFlight.current = false
      setPending(false)
    }
  }
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (loading) return <LoadingState>Se încarcă abonamentele...</LoadingState>
  return <>
    <div className="page-header"><h2>Abonamentul meu</h2><p className="subtitle">Perioade de acces, beneficii și oferte disponibile.</p></div>
    <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
    {pending && <InlineAlert tone="info">Se procesează simularea…</InlineAlert>}
    <div className="card">
      <div className="card-header"><h3>Plan curent</h3><span className={current ? 'badge badge-active' : 'badge badge-expired'}>{current ? 'Activ' : 'Inactiv'}</span></div>
      {current ? <>
        <h3>{current.tip.denumire}</h3>
        <p>Început: {formatMembershipTime(current.dataActivare)}</p>
        <p>Expirare exclusivă: {formatMembershipTime(current.dataExpirare)}</p>
        <p>Acces rămas: {Math.max(0, Math.ceil((Date.parse(current.dataExpirare) - Date.parse(eligibility.evaluatedAt)) / 86400000))} zile (aproximativ).</p>
        <Benefits codes={current.tip.entitlements} />
        <HistoricalTerms membership={current} />
        {eligibility.localSimulationEnabled && <>
          {hasSuccessor && <InlineAlert tone="info"><span id="scheduled-renewal">
            Ai deja o reînnoire programată pentru perioada curentă. Poți modifica abonamentul după ce începe perioada următoare.
          </span></InlineAlert>}
          <div className="membership-actions">
            <button type="button" className="btn-secondary" disabled={actionsDisabled} aria-describedby={actionDescription}
              onClick={() => simulate('renew', { membershipId: current.id })}>Simulează reînnoirea</button>
            <button type="button" className="btn-secondary" disabled={actionsDisabled} aria-describedby={actionDescription}
              onClick={() => simulate('end', { membershipId: current.id })}>Simulează încheierea</button>
          </div>
        </>}
      </> : <EmptyState>{eligibility.reason === 'MEMBERSHIP_EXPIRED' ? 'Abonamentul a expirat. Beneficiile restricționate nu mai sunt disponibile.'
        : eligibility.reason === 'MEMBERSHIP_NOT_STARTED' ? 'Abonamentul este programat pentru o perioadă viitoare.'
        : 'Nu ai un abonament activ.'}</EmptyState>}
    </div>
    <div className="card">
      <div className="card-header"><h3>Oferte disponibile</h3></div>
      <InlineAlert tone="info">{eligibility.localSimulationEnabled
        ? 'Mod demonstrativ local: activarea, schimbarea și reînnoirea sunt simulate, fără plăți sau facturare automată.'
        : 'Achiziția cu plată nu este încă disponibilă. Activarea gratuită este dezactivată.'}</InlineAlert>
      {offers.filter(offer => offer.disponibil).length === 0 ? <EmptyState>Nu există oferte disponibile momentan.</EmptyState>
        : <div className="plans-grid">{offers.filter(offer => offer.disponibil).map(offer => <div className="plan-card" key={offer.id}>
          <h3>{offer.denumire}</h3><div className="plan-price">{formatMoney(offer.pretBani, offer.moneda)}</div>
          <p>{offer.durataZile} zile</p><p>{offer.beneficii}</p><Benefits codes={offer.entitlements} />
          {current?.tip.id === offer.id ? <span className="badge badge-active">Plan curent</span>
            : eligibility.localSimulationEnabled && <button type="button" className="btn-primary" disabled={actionsDisabled} aria-describedby={actionDescription}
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
