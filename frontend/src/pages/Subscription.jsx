import { useCallback, useRef, useState } from 'react'
import { useSearchParams } from 'react-router'
import { CalendarClock, Check, CreditCard, Ticket } from 'lucide-react'
import { LoadingState, EmptyState, InlineAlert, ErrorState } from '../components/feedback/Feedback'
import { IconTile, MemberHeader } from '../components/member/MemberUI'
import { useAuth } from '../auth/useAuth'
import { useAsyncResource } from '../hooks/useAsyncResource'
import { useCatalogueEvents } from '../hooks/useCatalogueEvents'
import { useCheckoutVerification } from '../hooks/useCheckoutVerification'
import { useFeedback } from '../hooks/useFeedback'
import { entitlementLabels, validityLabels, formatMoney, formatMembershipTime } from '../utils/membership'
import { redirectToCheckout } from '../utils/checkout'
import api, { businessErrorMessage, getTipuriAbonament } from '../../api'

function purchaseTerms(offer) {
  return JSON.stringify([offer.denumire, offer.pretBani, offer.moneda, offer.durataZile,
    offer.beneficii, [...(offer.entitlements ?? [])].sort()])
}

function Benefits({ codes = [] }) {
  return codes.length > 0 && <ul className="member-benefits">{codes.map(code => <li key={code}><Check size={15} aria-hidden="true" />{entitlementLabels[code]}</li>)}</ul>
}
function HistoricalTerms({ membership, stripeEnabled }) {
  return <>{membership.termeni === 'LEGACY_ESTIMATE'
    ? <p className="member-term">Condiții istorice estimate din oferta disponibilă la migrare; prețul achiziției nu a fost înregistrat.</p>
    : <p className="member-term">Condiții păstrate pentru această perioadă: {formatMoney(membership.tip.pretBani, membership.tip.moneda)}.
      {membership.sursa === 'STRIPE' ? ' Plată verificată prin Stripe.' : !stripeEnabled && ' Simulare locală; nu reprezintă o plată.'}</p>}</>
}

export default function Subscription() {
  const { account } = useAuth()
  const [search, setSearch] = useSearchParams()
  const { feedback, showError, showSuccess, clearFeedback } = useFeedback()
  const [pending, setPending] = useState(false)
  const [checkoutBusy, setCheckoutBusy] = useState(false)
  const [cancellationBusy, setCancellationBusy] = useState(false)
  const [selection, setSelection] = useState(null)
  const [hasOpenCheckout, setHasOpenCheckout] = useState(false)
  const [checkoutRevision, setCheckoutRevision] = useState(0)
  const submissionInFlight = useRef(false)
  const load = useCallback(async signal => {
    const [offers, current, history, eligibility] = await Promise.all([
      getTipuriAbonament({ signal }),
      api.get('/abonamente/client/' + account.id + '/activ', { signal }),
      api.get('/abonamente/client/' + account.id + '/istoric', { signal }),
      api.get('/abonamente/client/' + account.id + '/eligibilitate', { signal }),
    ])
    return { offers: offers.data, current: current.status === 204 ? null : current.data, history: history.data, eligibility: eligibility.data }
  }, [account.id])
  const { data, loading, error, reload, refresh } = useAsyncResource(load, { offers: [], current: null, history: [], eligibility: {} })
  useCatalogueEvents(refresh)
  const { offers, current, history, eligibility } = data
  const selectedOffer = selection && offers.find(offer => offer.id === selection.id && offer.disponibil
    && offer.checkoutAvailable && purchaseTerms(offer) === selection.terms)
  if (selection && !selectedOffer) setSelection(null)
  const stripeEnabled = eligibility.stripeEnabled === true
  const localSimulation = eligibility.localSimulationEnabled && !stripeEnabled
  const canSimulate = localSimulation && current?.sursa !== 'STRIPE'
  const checkoutReturn = search.get('checkout')
  const blocksCheckout = current || history.some(item => item.validitate === 'FUTURE')
  const hasPaidOffers = offers.some(offer => offer.disponibil && offer.checkoutAvailable)
  const returned = checkoutReturn === 'returned'
  const [verification, setVerification] = useCheckoutVerification(
    stripeEnabled || hasPaidOffers || returned || history.some(item => item.sursa === 'STRIPE'), returned, reload, checkoutRevision)
  const subscription = verification.subscription
  const verifyingPayment = verification.state === 'PENDING' ||
    (returned && ['CHECKING', 'OPEN', 'CREATING'].includes(verification.state))
  const paymentLocked = blocksCheckout || verifyingPayment || ['CHECKING', 'FULFILLED'].includes(verification.state)
  const hasSuccessor = Boolean(current && history.some(item => item.predecessorId === current.id))
  const actionsDisabled = pending || checkoutBusy || hasSuccessor || verifyingPayment || verification.state === 'FULFILLED'
  const actionDescription = hasSuccessor ? 'scheduled-renewal' : undefined
  const cancelSubscription = async () => {
    if (submissionInFlight.current || !subscription?.canCancel ||
      !window.confirm('Oprești reînnoirea automată? Accesul rămâne disponibil până la expirarea perioadei plătite.')) return
    submissionInFlight.current = true
    setCancellationBusy(true)
    clearFeedback()
    try {
      const { data } = await api.post('/abonamente/subscription/cancel', { membershipId: verification.membershipId })
      setVerification(data)
      if (data.state === 'NONE') await reload()
    } catch (failure) {
      showError(businessErrorMessage(failure, 'Anularea abonamentului nu a putut fi confirmată. Încearcă din nou.'))
    } finally {
      submissionInFlight.current = false
      setCancellationBusy(false)
    }
  }
  const simulate = async (action, payload) => {
    if (!canSimulate || submissionInFlight.current || actionsDisabled) return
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
    } catch (failure) {
      if (failure.response?.data?.error === 'CHECKOUT_BLOCKS_SIMULATION') setHasOpenCheckout(true)
      showError(businessErrorMessage(failure, 'Simularea nu a putut fi finalizată.'))
    }
    finally {
      submissionInFlight.current = false
      setPending(false)
    }
  }
  const checkout = async (offer, cancel = false) => {
    if (submissionInFlight.current || (!cancel && (!selectedOffer || selectedOffer !== offer || paymentLocked))) return
    submissionInFlight.current = true
    setCheckoutBusy(true)
    clearFeedback()
    let leaving = false
    try {
      if (cancel) {
        await api.post('/abonamente/checkout/cancel')
        setHasOpenCheckout(false)
        setCheckoutRevision(previous => previous + 1)
        setSearch(previous => {
          const next = new URLSearchParams(previous)
          next.delete('checkout')
          return next
        }, { replace: true })
        showSuccess('Sesiunea Checkout a fost închisă.')
      } else {
        const { data: session } = await api.post('/abonamente/checkout', { tipId: offer.id })
        redirectToCheckout(session.url)
        leaving = true
      }
    } catch (failure) {
      if (['CHECKOUT_ALREADY_OPEN', 'CHECKOUT_BLOCKS_SIMULATION'].includes(failure.response?.data?.error)) setHasOpenCheckout(true)
      if (failure.response?.data?.error === 'CHECKOUT_PENDING_VERIFICATION') setCheckoutRevision(previous => previous + 1)
      showError(businessErrorMessage(failure, 'Cererea Checkout nu a putut fi finalizată.'))
    } finally {
      if (!leaving) {
        submissionInFlight.current = false
        setCheckoutBusy(false)
      }
    }
  }
  const remainingDays = Math.max(0, Math.ceil((Date.parse(current?.dataExpirare) - Date.parse(eligibility.evaluatedAt)) / 86400000))
  const availableOffers = offers.filter(offer => offer.disponibil)
  const selectionDisabled = Boolean(paymentLocked || pending || checkoutBusy)

  return <div className="member-page">
    <MemberHeader icon={Ticket} title="Abonamentul meu" description="Consultă perioada de acces, beneficiile și ofertele disponibile." />
    {error ? <ErrorState error={error} onRetry={reload} /> : loading ? <LoadingState>Se încarcă abonamentele...</LoadingState> : <>
      <div className="member-checkout-notices">
      <InlineAlert tone={feedback?.tone}>{feedback?.text}</InlineAlert>
      {verifyingPayment && <InlineAlert tone="info">{verification.delayed
        ? 'Verificarea plății durează mai mult. Poți verifica din nou starea fără să începi o altă plată.'
        : 'Plata trebuie verificată înainte de activarea abonamentului.'}</InlineAlert>}
      {verification.delayed && verification.state !== 'FULFILLED' && <button type="button" className="btn-secondary member-action"
        onClick={() => setCheckoutRevision(previous => previous + 1)}>Verifică din nou starea plății</button>}
      {verification.state === 'FULFILLED' && <InlineAlert tone="success">Plata a fost verificată. Perioada achiziționată este în detaliile abonamentului.</InlineAlert>}
      {returned && verification.state === 'NONE' && <InlineAlert tone="info">Nu există o plată în curs de verificare.</InlineAlert>}
      {checkoutReturn === 'canceled' && !verifyingPayment && verification.state !== 'FULFILLED' &&
        <InlineAlert tone="info">Ai revenit din Checkout. Poți relua plata sau închide sesiunea Stripe.</InlineAlert>}
      {!verifyingPayment && verification.state !== 'FULFILLED' && (checkoutReturn === 'canceled' || hasOpenCheckout) && <button type="button" className="btn-secondary member-action"
        disabled={pending || checkoutBusy} onClick={() => checkout(null, true)}>Închide sesiunea Checkout</button>}
      {checkoutBusy && <InlineAlert tone="info">Se procesează cererea Checkout…</InlineAlert>}
      {canSimulate && pending && <InlineAlert tone="info">Se procesează simularea…</InlineAlert>}
      </div>
      <section className="member-panel member-current" aria-labelledby="membership-current">
        <div className="member-section-heading"><h3 id="membership-current">Plan curent</h3><span className={current ? 'badge badge-active' : 'badge badge-basic'}>{current ? 'Activ' : 'Inactiv'}</span></div>
        {current ? <div className="member-period">
          <h4>{current.tip.denumire}</h4>
          <div className="member-period-dates">
            <p>Început: <time dateTime={current.dataActivare}>{formatMembershipTime(current.dataActivare)}</time></p>
            <p>Expirare exclusivă: <time dateTime={current.dataExpirare}>{formatMembershipTime(current.dataExpirare)}</time></p>
          </div>
          {Number.isFinite(remainingDays) && <p className="member-access">Acces rămas: {remainingDays} zile (aproximativ).</p>}
          <Benefits codes={current.tip.entitlements} />
          <HistoricalTerms membership={current} stripeEnabled={stripeEnabled} />
          {canSimulate && <>
            {hasSuccessor && <InlineAlert tone="info"><span id="scheduled-renewal">
              Ai deja o reînnoire programată pentru perioada curentă. Poți modifica abonamentul după ce începe perioada următoare.
            </span></InlineAlert>}
            <div className="membership-actions">
              <button type="button" className="btn-secondary member-action" disabled={actionsDisabled} aria-describedby={actionDescription}
                onClick={() => simulate('renew', { membershipId: current.id })}>Simulează reînnoirea</button>
              <button type="button" className="btn-secondary member-action" disabled={actionsDisabled} aria-describedby={actionDescription}
                onClick={() => simulate('end', { membershipId: current.id })}>Simulează încheierea</button>
            </div>
          </>}
        </div> : <div className="member-empty"><EmptyState>{eligibility.reason === 'MEMBERSHIP_EXPIRED' ? 'Abonamentul a expirat. Beneficiile restricționate nu mai sunt disponibile.'
          : eligibility.reason === 'MEMBERSHIP_NOT_STARTED' ? 'Abonamentul este programat pentru o perioadă viitoare.'
          : 'Nu ai un abonament activ.'}</EmptyState></div>}
        {(subscription?.endedAt || subscription?.scheduledAt || subscription?.canCancel) && <div className="member-renewal">
          <h4><CalendarClock size={18} aria-hidden="true" /> Reînnoire automată</h4>
          {subscription.endedAt ? <p>Abonamentul Stripe s-a încheiat la {formatMembershipTime(subscription.endedAt)}.</p>
            : subscription.scheduledAt && <p>Anulare programată pentru {formatMembershipTime(subscription.scheduledAt)}.
              Accesul rămâne disponibil până la expirarea perioadei plătite.</p>}
          {subscription.canCancel && <button type="button" className="btn-secondary member-action"
            disabled={cancellationBusy} onClick={cancelSubscription}>
            {cancellationBusy ? 'Se confirmă anularea…' : 'Anulează reînnoirea automată'}
          </button>}
        </div>}
      </section>
      <section className="member-section" aria-labelledby="membership-offers">
        <h3 id="membership-offers">Oferte disponibile</h3>
        {hasPaidOffers && !blocksCheckout && verification.state === 'FULFILLED' && <InlineAlert tone="info">
          Poți cumpăra un nou abonament după ce Stripe confirmă încheierea abonamentului și expiră accesul plătit.
        </InlineAlert>}
        {!stripeEnabled && <InlineAlert tone="info">{localSimulation
          ? 'Mod demonstrativ local: activarea, schimbarea și reînnoirea sunt simulate, fără plăți sau facturare automată.'
          : !hasPaidOffers && 'Achiziția cu plată nu este încă disponibilă. Activarea gratuită este dezactivată.'}</InlineAlert>}
        {hasPaidOffers && blocksCheckout && <InlineAlert tone="info">Poți selecta o ofertă cu plată după încheierea perioadelor de abonament active sau programate.</InlineAlert>}
        {availableOffers.length === 0 ? <div className="member-panel member-empty"><EmptyState>Nu există oferte disponibile momentan.</EmptyState></div>
          : <div className="member-card-grid member-offers" role="group" aria-labelledby="membership-offers">{availableOffers.map(offer => <article
            className="plan-card member-panel member-offer" data-selected={selectedOffer?.id === offer.id} key={offer.id}>
            <IconTile icon={Ticket} />
            <div><h4>{offer.denumire}</h4><div className="plan-price">{formatMoney(offer.pretBani, offer.moneda)}</div></div>
            <div className="member-offer-details">
              <p>{offer.durataZile} zile</p>
              {offer.beneficii && <p>{offer.beneficii}</p>}
              <Benefits codes={offer.entitlements} />
              {offer.checkoutAvailable && <p id={'offer-terms-' + offer.id}>{formatMoney(offer.pretBani, offer.moneda)} la fiecare {offer.durataZile} de zile. Abonamentul se reînnoiește automat.</p>}
            </div>
            {offer.checkoutAvailable && <>
              <label className="member-offer-selector"><input type="radio" name="checkout-offer" checked={selectedOffer?.id === offer.id}
                aria-describedby={'offer-terms-' + offer.id} disabled={selectionDisabled}
                onChange={() => setSelection({ id: offer.id, terms: purchaseTerms(offer) })} /> Selectează {offer.denumire}</label>
              {selectedOffer?.id === offer.id && <button type="button" className="btn-primary member-action"
                disabled={selectionDisabled} onClick={() => checkout(offer)}><CreditCard size={17} aria-hidden="true" /> Plătește acum</button>}
            </>}
            {current?.tip.id === offer.id ? <span className="badge badge-active">Plan curent</span>
              : canSimulate && <button type="button" className="btn-primary member-action" disabled={actionsDisabled} aria-describedby={actionDescription}
                onClick={() => simulate(current ? 'replace' : 'acquire', current ? { membershipId: current.id, tipId: offer.id } : { tipId: offer.id })}>
                {current ? 'Simulează schimbarea' : 'Simulează activarea'}
              </button>}
          </article>)}</div>}
      </section>
      <section className="member-section" aria-labelledby="membership-history">
        <h3 id="membership-history">Istoric abonamente</h3>
        {history.length === 0 ? <div className="member-panel member-empty"><EmptyState>Nu există abonamente în istoric.</EmptyState></div>
          : <div className="member-history">{history.map(item => <article className="member-panel member-period" key={item.id}
            aria-labelledby={'period-name-' + item.id + ' period-state-' + item.id}>
            <div className="member-history-heading">
              <strong id={'period-name-' + item.id}>{item.tip.denumire}</strong>
              <span id={'period-state-' + item.id} className={'badge ' + (item.validitate === 'ACTIVE' ? 'badge-active' : item.validitate === 'FUTURE' ? 'badge-pending' : 'badge-basic')}>
                {validityLabels[item.validitate]}
              </span>
            </div>
            <p className="member-history-dates">{formatMembershipTime(item.dataActivare)} — {formatMembershipTime(item.dataExpirare)}</p>
            {item.incheiatLa && <p className="member-history-dates">{item.sursa === 'LEGACY' ? 'Încheiat cel târziu: ' : 'Încheiat efectiv: '}{formatMembershipTime(item.incheiatLa)}</p>}
            <Benefits codes={item.tip.entitlements} />
            <HistoricalTerms membership={item} stripeEnabled={stripeEnabled} />
          </article>)}</div>}
      </section>
    </>}
  </div>
}
