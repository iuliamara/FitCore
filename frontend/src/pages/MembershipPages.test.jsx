import { act, cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MemoryRouter } from 'react-router'
import App from '../App'
import { accounts, deferred, mockApi, reply } from '../test/mockApi'

const offer = { id: 1, denumire: 'Configurable offer', pretBani: 1999, moneda: 'RON', durataZile: 30, beneficii: 'Descriere liberă',
  entitlements: ['GYM_ACCESS', 'GROUP_CLASS_BOOKING'], esteActiv: true, disponibil: true, necesitaRevizuire: false }
const alternateOffer = { ...offer, id: 2, denumire: 'Other plan', entitlements: ['GYM_ACCESS'] }
const period = () => ({ id: 11, tip: { ...offer }, dataActivare: '2031-04-05T12:00:00Z', dataExpirare: '2031-05-05T12:00:00Z',
  esteActiv: true, validitate: 'ACTIVE', stare: 'OPEN', sursa: 'LOCAL_SIMULATION', termeni: 'CAPTURED', predecessorId: null })
const mount = (route = '/member/membership') => render(<MemoryRouter initialEntries={[route]}><App /></MemoryRouter>)

describe('membership pages with the actual provider, routes and API client', () => {
  let server, current, history, catalog, enabled, reason, stripeEnabled
  beforeEach(() => {
    server = mockApi(accounts.CLIENT); current = null; history = []; catalog = [{ ...offer }]; enabled = true; reason = 'MEMBERSHIP_REQUIRED'
    stripeEnabled = false
    server.on('GET', '/abonamente/tipuri', config => reply(config, catalog))
    server.on('GET', '/abonamente/client/3/activ', config => reply(config, current, current ? 200 : 204))
    server.on('GET', '/abonamente/client/3/istoric', config => reply(config, history))
    server.on('GET', '/abonamente/client/3/eligibilitate', config => reply(config, { valid: Boolean(current), membershipId: current?.id,
      entitlements: current?.tip.entitlements || [], reason, evaluatedAt: '2031-04-05T12:00:00Z', localSimulationEnabled: enabled, stripeEnabled }))
  })
  afterEach(() => { cleanup(); server.restore() })

  function stubAcquisition() {
    server.on('POST', '/abonamente/local/acquire', (config, { tipId }) => {
      current = { ...period(), id: 11 + history.length, tip: { ...catalog.find(item => item.id === tipId) } }
      history = [current, ...history]
      reason = null
      return reply(config, current, 201)
    })
  }

  const lifecycleRequests = () => server.requests.filter(request => request.path.startsWith('/abonamente/local/'))
    .map(({ path, body }) => ({ path, body }))

  function expectMembershipReload(action) {
    const mutation = server.requests.findLastIndex(request => request.path === `/abonamente/local/${action}`)
    expect(mutation).toBeGreaterThanOrEqual(0)
    expect(server.requests.slice(mutation + 1).filter(request => request.method === 'GET').map(request => request.path)).toEqual(
      expect.arrayContaining(['/abonamente/tipuri', '/abonamente/client/3/activ', '/abonamente/client/3/istoric', '/abonamente/client/3/eligibilitate']),
    )
    expect(screen.queryByText('Se procesează simularea…')).not.toBeInTheDocument()
    expect(screen.queryByText('Se încarcă abonamentele...')).not.toBeInTheDocument()
  }

  function offerAction(name, action) {
    const offerCard = screen.getByRole('heading', { name }).closest('.plan-card')
    return within(offerCard).getByRole('button', { name: action })
  }

  it('renders no membership, available offers, structured benefits and exact prices', async () => {
    mount()
    expect(await screen.findByText('Nu ai un abonament activ.')).toBeVisible()
    expect(screen.getByText('19,99 RON')).toBeVisible()
    expect(screen.getByText('Rezervări clase de grup')).toBeVisible()
    expect(screen.getByText('Nu există abonamente în istoric.')).toBeVisible()
    expect(screen.getByRole('button', { name: 'Simulează activarea' })).toBeVisible()
    expect(screen.getByText(/activarea, schimbarea și reînnoirea sunt simulate/)).toBeVisible()
  })
  it('renders active snapshot conditions, remaining period and current-plan indication', async () => {
    current = period(); history = [current]; reason = null
    mount()
    expect(await screen.findByText('Plan curent', { selector: 'span' })).toBeVisible()
    expect(screen.getByText(/Acces rămas: 30 zile/)).toBeVisible()
    expect(screen.getByText(/Expirare exclusivă:/)).toHaveTextContent('UTC')
    expect(screen.getByRole('button', { name: 'Simulează reînnoirea' })).toBeEnabled()
    expect(screen.queryByRole('button', { name: 'Simulează activarea' })).not.toBeInTheDocument()
  })
  it('refreshes current offers without replacing purchased terms in membership history', async () => {
    current = period(); history = [current]
    mount()
    const snapshot = await screen.findByRole('article', { name: /Configurable offer.*Activ/ })
    expect(within(snapshot).getByText(/19,99 RON/)).toBeVisible()
    catalog = [{ ...offer, denumire: 'Updated catalogue offer', pretBani: 2499, entitlements: ['GYM_ACCESS'] }]
    await act(async () => window.dispatchEvent(new Event('focus')))
    expect(await screen.findByRole('heading', { name: 'Updated catalogue offer' })).toBeVisible()
    expect(within(snapshot).getByText(/19,99 RON/)).toBeVisible()
    expect(within(snapshot).getByText('Rezervări clase de grup')).toBeVisible()
  })
  it('shows expiration and preserves membership history without claiming current benefits', async () => {
    history = [{ ...period(), esteActiv: false, validitate: 'EXPIRED', dataActivare: '2031-03-01T12:00:00Z', dataExpirare: '2031-04-01T12:00:00Z' }]
    reason = 'MEMBERSHIP_EXPIRED'; mount()
    expect(await screen.findByText(/Abonamentul a expirat. Beneficiile restricționate/)).toBeVisible()
    expect(within(screen.getByRole('region', { name: 'Istoric abonamente' })).getByText('Expirat', { exact: true })).toBeVisible()
  })
  it('shows future periods and explicitly uncertain legacy terms', async () => {
    history = [{ ...period(), validitate: 'FUTURE', termeni: 'LEGACY_ESTIMATE', sursa: 'LEGACY', tip: { ...offer, pretBani: null } }]
    reason = 'MEMBERSHIP_NOT_STARTED'; mount()
    expect(await screen.findByText('Abonamentul este programat pentru o perioadă viitoare.')).toBeVisible()
    expect(screen.getByText(/prețul achiziției nu a fost înregistrat/)).toBeVisible()
    expect(screen.queryByText(/Condiții păstrate pentru această perioadă/)).not.toBeInTheDocument()
  })
  it('excludes archived offers from acquisition options and handles an empty catalog', async () => {
    catalog = [{ ...offer, denumire: 'Archived hidden', esteActiv: false, disponibil: false }]
    mount()
    expect(await screen.findByText('Nu există oferte disponibile momentan.')).toBeVisible()
    expect(screen.queryByText('Archived hidden')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Simulează activarea' })).not.toBeInTheDocument()
  })
  it('hides all payment-free actions when local simulation is disabled', async () => {
    current = period(); history = [current]; enabled = false; mount()
    expect(await screen.findByText(/Activarea gratuită este dezactivată/)).toBeVisible()
    expect(screen.queryByRole('button', { name: /Simulează/ })).not.toBeInTheDocument()
  })
  it('shows all mapped offers and omits simulation controls and warnings in Stripe mode', async () => {
    stripeEnabled = true
    history = [{ ...period(), esteActiv: false, validitate: 'EXPIRED' }]
    catalog = ['Basic', 'Full', 'VIP Annual'].map((denumire, index) => ({
      ...offer, id: index + 20, denumire, checkoutAvailable: true,
    }))
    server.on('GET', '/abonamente/checkout/status', config => reply(config, { state: 'NONE' }))
    mount()
    for (const plan of catalog) {
      expect(await screen.findByRole('radio', { name: new RegExp(plan.denumire) })).toBeVisible()
    }
    expect(screen.queryByRole('button', { name: /Simuleaz/ })).not.toBeInTheDocument()
    expect(screen.queryByText(/Mod demonstrativ local|Activarea gratuită este dezactivată|Simulare locală;/)).not.toBeInTheDocument()
    expect(screen.getByText(/Condiții păstrate pentru această perioadă/)).toBeVisible()
  })

  it('hides local transitions for a paid period in offline mode', async () => {
    current = { ...period(), sursa: 'STRIPE' }
    catalog = [{ ...offer }, alternateOffer]
    mount()
    expect(await screen.findByText(/Plată verificată prin Stripe/)).toBeVisible()
    expect(screen.queryByRole('button', { name: /Simuleaz/ })).not.toBeInTheDocument()
  })
  it('acquires through the explicit local route with only the server offer target', async () => {
    server.on('POST', '/abonamente/local/acquire', config => { current = period(); history = [current]; return reply(config, current, 201) })
    mount(); await userEvent.click(await screen.findByRole('button', { name: 'Simulează activarea' }))
    expect(await screen.findByText('Abonamentul a fost activat în simularea locală. Nu s-a efectuat o plată.')).toBeVisible()
    expect(server.requests.find(request => request.path === '/abonamente/local/acquire').body).toEqual({ tipId: 1 })
    expect(within(screen.getByRole('region', { name: 'Istoric abonamente' })).getByText('Activ', { exact: true })).toBeVisible()
  })
  it('shows predictable conflicting acquisition feedback and retains authentication', async () => {
    server.on('POST', '/abonamente/local/acquire', config => reply(config, { error: 'MEMBERSHIP_ALREADY_EXISTS' }, 409))
    mount(); await userEvent.click(await screen.findByRole('button', { name: 'Simulează activarea' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Ai deja un abonament curent sau programat')
    expect(screen.getByLabelText('Contul curent')).toHaveTextContent(accounts.CLIENT.nume)
    expect(server.requests.filter(request => request.path === '/abonamente/local/acquire')).toHaveLength(1)
  })
  it('creates an adjacent renewal and prevents a second UI renewal intent', async () => {
    current = period(); history = [current]
    server.on('POST', '/abonamente/local/renew', config => {
      history = [current, { ...period(), id: 12, predecessorId: 11, validitate: 'FUTURE', dataActivare: current.dataExpirare, dataExpirare: '2031-06-04T12:00:00Z' }]
      return reply(config, history[1], 201)
    })
    mount(); await userEvent.click(await screen.findByRole('button', { name: 'Simulează reînnoirea' }))
    expect(await screen.findByText(/Reînnoire simulată: perioada viitoare/)).toBeVisible()
    expect(within(screen.getByRole('region', { name: 'Istoric abonamente' })).getByText('Programat', { exact: true })).toBeVisible()
    expect(screen.getByRole('button', { name: 'Simulează reînnoirea' })).toBeDisabled()
    expect(server.requests.find(request => request.path === '/abonamente/local/renew').body).toEqual({ membershipId: 11 })
  })
  it('acquires then renews and explains why further transitions send no requests', async () => {
    server.on('POST', '/abonamente/local/acquire', config => {
      current = period(); history = [current]
      catalog = [...catalog, alternateOffer]
      return reply(config, current, 201)
    })
    server.on('POST', '/abonamente/local/renew', config => {
      const successor = { ...period(), id: 12, predecessorId: current.id, validitate: 'FUTURE',
        dataActivare: current.dataExpirare, dataExpirare: '2031-06-04T12:00:00Z' }
      history = [successor, current]
      return reply(config, successor, 201)
    })
    mount()
    await userEvent.click(await screen.findByRole('button', { name: 'Simulează activarea' }))
    const renew = await screen.findByRole('button', { name: 'Simulează reînnoirea' })
    expect(renew).toBeEnabled()
    expectMembershipReload('acquire')
    await userEvent.click(renew)
    expect(await within(screen.getByRole('region', { name: 'Istoric abonamente' })).findByText('Programat', { exact: true })).toBeVisible()
    const blockedActions = screen.getAllByRole('button', { name: /Simulează (reînnoirea|încheierea|schimbarea)/ })
    expect(blockedActions).toHaveLength(3)
    for (const action of blockedActions) {
      expect(action).toBeDisabled()
      await userEvent.click(action)
    }
    expect(lifecycleRequests()).toEqual([
      { path: '/abonamente/local/acquire', body: { tipId: 1 } },
      { path: '/abonamente/local/renew', body: { membershipId: 11 } },
    ])
    expect(screen.getByText(/Ai deja o reînnoire programată pentru perioada curentă/)).toBeVisible()
    expectMembershipReload('renew')
  })
  it('acquires then replaces on the same page and enables actions for the new current period', async () => {
    catalog = [offer, alternateOffer]
    stubAcquisition()
    server.on('POST', '/abonamente/local/replace', (config, { membershipId, tipId }) => {
      const old = { ...current, validitate: 'REPLACED', stare: 'REPLACED', esteActiv: false }
      current = { ...period(), id: 12, predecessorId: membershipId, tip: { ...catalog.find(item => item.id === tipId) } }
      history = [current, old]
      return reply(config, current, 201)
    })
    mount()
    await screen.findByText('Nu ai un abonament activ.')
    await userEvent.click(offerAction(offer.denumire, 'Simulează activarea'))
    await screen.findByRole('button', { name: 'Simulează reînnoirea' })
    expectMembershipReload('acquire')
    const replace = offerAction(alternateOffer.denumire, 'Simulează schimbarea')
    expect(replace).toBeEnabled()
    await userEvent.click(replace)
    expect(await within(screen.getByRole('region', { name: 'Istoric abonamente' })).findByText('Înlocuit', { exact: true })).toBeVisible()
    expect(screen.getByRole('button', { name: 'Simulează reînnoirea' })).toBeEnabled()
    expect(offerAction(offer.denumire, 'Simulează schimbarea')).toBeEnabled()
    expect(lifecycleRequests()).toEqual([
      { path: '/abonamente/local/acquire', body: { tipId: 1 } },
      { path: '/abonamente/local/replace', body: { membershipId: 11, tipId: 2 } },
    ])
    expectMembershipReload('replace')
  })
  it('ends a confirmed membership and allows another acquisition without refreshing the page', async () => {
    current = period(); history = [current]
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)
    stubAcquisition()
    server.on('POST', '/abonamente/local/end', config => {
      const ended = { ...current, validitate: 'ENDED', stare: 'ENDED', esteActiv: false }
      current = null; history = [ended]; reason = 'MEMBERSHIP_ENDED'
      return reply(config, ended)
    })
    mount()
    const end = await screen.findByRole('button', { name: 'Simulează încheierea' })
    expect(end).toBeEnabled()
    await userEvent.click(end)
    expect(confirm).toHaveBeenCalledOnce()
    expect(await within(screen.getByRole('region', { name: 'Istoric abonamente' })).findByText('Încheiat', { exact: true })).toBeVisible()
    expectMembershipReload('end')
    const acquire = screen.getByRole('button', { name: 'Simulează activarea' })
    expect(acquire).toBeEnabled()
    await userEvent.click(acquire)
    expect(await screen.findByRole('button', { name: 'Simulează încheierea' })).toBeEnabled()
    expect(within(screen.getByRole('region', { name: 'Istoric abonamente' })).getByText('Încheiat', { exact: true })).toBeVisible()
    expect(lifecycleRequests()).toEqual([
      { path: '/abonamente/local/end', body: { membershipId: 11 } },
      { path: '/abonamente/local/acquire', body: { tipId: 1 } },
    ])
    expectMembershipReload('acquire')
  })
  it('cancels the end confirmation and permits a different valid action', async () => {
    current = period(); history = [current]; catalog = [offer, alternateOffer]
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false)
    server.on('POST', '/abonamente/local/replace', config => {
      const old = { ...current, validitate: 'REPLACED', stare: 'REPLACED', esteActiv: false }
      current = { ...period(), id: 12, predecessorId: 11, tip: { ...alternateOffer } }
      history = [current, old]
      return reply(config, current, 201)
    })
    mount()
    const end = await screen.findByRole('button', { name: 'Simulează încheierea' })
    await userEvent.click(end)
    expect(confirm).toHaveBeenCalledOnce()
    expect(lifecycleRequests()).toEqual([])
    expect(end).toBeEnabled()
    expect(screen.queryByText('Se procesează simularea…')).not.toBeInTheDocument()
    await userEvent.click(offerAction(alternateOffer.denumire, 'Simulează schimbarea'))
    expect(await within(screen.getByRole('region', { name: 'Istoric abonamente' })).findByText('Înlocuit', { exact: true })).toBeVisible()
    expect(lifecycleRequests()).toEqual([{ path: '/abonamente/local/replace', body: { membershipId: 11, tipId: 2 } }])
    expectMembershipReload('replace')
  })
  it('blocks duplicate submits while pending and unlocks after rejection so the member can retry', async () => {
    const failure = deferred()
    server.on('POST', '/abonamente/local/acquire', async config => {
      await failure.promise
      return reply(config, { error: 'MEMBERSHIP_CONFLICT' }, 409)
    })
    mount()
    const acquire = await screen.findByRole('button', { name: 'Simulează activarea' })
    await userEvent.dblClick(acquire)
    expect(acquire).toBeDisabled()
    expect(screen.getByText('Se procesează simularea…')).toBeVisible()
    expect(lifecycleRequests()).toHaveLength(1)
    await act(async () => failure.resolve())
    expect(await screen.findByRole('alert')).toHaveTextContent('Abonamentul a fost modificat de o altă cerere')
    expect(screen.queryByText('Se procesează simularea…')).not.toBeInTheDocument()
    expect(acquire).toBeEnabled()

    stubAcquisition()
    await userEvent.click(acquire)
    expect(await screen.findByRole('button', { name: 'Simulează reînnoirea' })).toBeEnabled()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(lifecycleRequests()).toEqual([
      { path: '/abonamente/local/acquire', body: { tipId: 1 } },
      { path: '/abonamente/local/acquire', body: { tipId: 1 } },
    ])
    expectMembershipReload('acquire')
  })
  it('holds actions through the post-mutation refresh and retries a failed refresh without repeating the mutation', async () => {
    const refresh = deferred()
    stubAcquisition()
    mount()
    const acquire = await screen.findByRole('button', { name: 'Simulează activarea' })
    server.on('GET', '/abonamente/client/3/eligibilitate', async config => {
      await refresh.promise
      return reply(config, null, 500)
    })
    await userEvent.click(acquire)
    expect(await screen.findByText('Se încarcă abonamentele...')).toBeVisible()
    expect(acquire).not.toBeInTheDocument()
    await act(async () => refresh.resolve())
    expect(await screen.findByRole('alert')).toHaveTextContent('Datele nu au putut fi încărcate')
    server.on('GET', '/abonamente/client/3/eligibilitate', config => reply(config, { valid: true, membershipId: current.id,
      localSimulationEnabled: true, evaluatedAt: '2031-04-06T12:00:00Z' }))
    await userEvent.click(screen.getByRole('button', { name: 'Reîncearcă' }))
    expect(await screen.findByRole('button', { name: 'Simulează reînnoirea' })).toBeEnabled()
    expect(screen.getByText(/Acces rămas: 29 zile/)).toBeVisible()
    expect(lifecycleRequests()).toEqual([{ path: '/abonamente/local/acquire', body: { tipId: 1 } }])
    expectMembershipReload('acquire')
  })
  it('keeps loading distinct from empty results', async () => {
    const pending = deferred()
    server.on('GET', '/abonamente/tipuri', async config => reply(config, await pending.promise))
    mount(); expect(await screen.findByText('Se încarcă abonamentele...')).toHaveAttribute('role', 'status')
    expect(screen.queryByText('Nu ai un abonament activ.')).not.toBeInTheDocument()
    await act(async () => pending.resolve(catalog))
    expect(await screen.findByText('Nu ai un abonament activ.')).toBeVisible()
  })
  it('reports a failed request and recovers through retry', async () => {
    server.on('GET', '/abonamente/tipuri', () => { throw new Error('Controlled offline') })
    mount(); expect(await screen.findByRole('alert')).toHaveTextContent('Datele nu au putut fi încărcate')
    expect(screen.queryByText('Nu ai un abonament activ.')).not.toBeInTheDocument()
    server.on('GET', '/abonamente/tipuri', config => reply(config, catalog))
    await userEvent.click(screen.getByRole('button', { name: 'Reîncearcă' }))
    expect(await screen.findByText('Nu ai un abonament activ.')).toBeVisible()
  })
  it('shows membership denial on assigned plans while preserving general plan display and session', async () => {
    server.on('GET', '/plans/client/3/active', config => reply(config, { error: 'MEMBERSHIP_EXPIRED', requiredEntitlement: 'PERSONALIZED_TRAINING_PROGRAM' }, 422))
    mount('/member/workout')
    expect(await screen.findByRole('alert')).toHaveTextContent('Abonamentul a expirat')
    expect(screen.getByRole('link', { name: 'Mergi la abonament' })).toHaveAttribute('href', '/member/membership')
    expect(screen.queryByRole('button', { name: 'Reîncearcă' })).not.toBeInTheDocument()
    expect(screen.getByText('Planuri generale')).toBeVisible()
    expect(screen.getByLabelText('Contul curent')).toHaveTextContent(accounts.CLIENT.nume)
  })
  it('shows trainer-request entitlement denial as business feedback', async () => {
    server.on('GET', '/utilizatori/antrenori', config => reply(config, [{ id: 1, nume: 'Synthetic Trainer', specializare: 'Fitness' }]))
    server.on('POST', '/colaborari/solicita', config => reply(config, { error: 'ENTITLEMENT_REQUIRED' }, 422))
    mount('/member/trainers')
    await userEvent.click(await screen.findByRole('button', { name: 'Solicită' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Abonamentul curent nu include acest serviciu')
    expect(screen.getByRole('link', { name: 'Mergi la abonament' })).toHaveAttribute('href', '/member/membership')
    expect(screen.getByLabelText('Contul curent')).toHaveTextContent(accounts.CLIENT.nume)
  })

  const admin = () => { server.setAccount(accounts.ADMIN); mount('/admin/subscriptions') }
  function expectCatalogueRefetch(method, path) {
    const requests = server.requests.filter(request => request.path === path || request.path === '/abonamente/tipuri')
    const index = requests.findLastIndex(request => request.method === method && request.path === path)
    expect(index).toBeGreaterThanOrEqual(0)
    expect(requests[index + 1]).toMatchObject({ method: 'GET', path: '/abonamente/tipuri' })
  }
  async function fillOffer() {
    await userEvent.click(await screen.findByRole('button', { name: 'Adaugă tip nou' }))
    await userEvent.type(screen.getByLabelText('Denumire'), 'Exact offer')
    await userEvent.type(screen.getByLabelText('Preț (RON)'), '19,99')
    await userEvent.click(screen.getByLabelText('Rezervări clase de grup'))
  }
  it('validates offer creation before sending and sends exact integer amounts and structured benefits', async () => {
    server.on('POST', '/abonamente', (config, data) => { catalog.push({ ...data, id: 2, esteActiv: true, disponibil: true }); return reply(config, catalog[1]) })
    admin(); await fillOffer()
    await userEvent.clear(screen.getByLabelText('Preț (RON)')); await userEvent.type(screen.getByLabelText('Preț (RON)'), '0')
    await userEvent.click(screen.getByRole('button', { name: 'Creează oferta' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Prețul trebuie să fie pozitiv')
    expect(server.requests.filter(request => request.method === 'POST' && request.path === '/abonamente')).toHaveLength(0)
    await userEvent.clear(screen.getByLabelText('Preț (RON)')); await userEvent.type(screen.getByLabelText('Preț (RON)'), '19,99')
    await userEvent.click(screen.getByRole('button', { name: 'Creează oferta' }))
    expect(await screen.findByText('Oferta a fost salvată. Condițiile perioadelor existente sunt păstrate.')).toBeVisible()
    expect(server.requests.find(request => request.method === 'POST' && request.path === '/abonamente').body)
      .toEqual({ denumire: 'Exact offer', pretBani: 1999, moneda: 'RON', durataZile: 30, beneficii: '', entitlements: ['GROUP_CLASS_BOOKING'] })
    expectCatalogueRefetch('POST', '/abonamente')
  })
  it('rejects an offer without configured entitlements', async () => {
    admin(); await fillOffer(); await userEvent.click(screen.getByLabelText('Rezervări clase de grup'))
    await userEvent.click(screen.getByRole('button', { name: 'Creează oferta' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Selectează cel puțin un beneficiu structurat')
  })
  it('edits supported terms and explains future acquisition scope', async () => {
    server.on('PUT', '/abonamente/1', (config, data) => { catalog = [{ ...catalog[0], ...data }]; return reply(config, null, 204) })
    admin(); await userEvent.click(await screen.findByRole('button', { name: 'Editează' }))
    expect(screen.getByLabelText('Preț (RON)')).toHaveValue('19.99')
    await userEvent.clear(screen.getByLabelText('Preț (RON)')); await userEvent.type(screen.getByLabelText('Preț (RON)'), '20.01')
    await userEvent.click(screen.getByRole('button', { name: 'Salvează modificările' }))
    expect(await screen.findByText('20,01 RON')).toBeVisible()
    expectCatalogueRefetch('PUT', '/abonamente/1')
    expect(screen.getByText(/Modificările ofertelor se aplică achizițiilor viitoare/)).toBeVisible()
  })
  it('archives and reactivates offers without deleting them', async () => {
    server.on('PUT', '/abonamente/1/arhiveaza', config => { catalog[0] = { ...catalog[0], esteActiv: false, disponibil: false }; return reply(config, catalog[0]) })
    server.on('PUT', '/abonamente/1/activeaza', config => { catalog[0] = { ...catalog[0], esteActiv: true, disponibil: true }; return reply(config, catalog[0]) })
    admin(); await userEvent.click(await screen.findByRole('button', { name: 'Arhivează' }))
    expect(await screen.findByRole('cell', { name: 'Arhivat' })).toBeVisible()
    expectCatalogueRefetch('PUT', '/abonamente/1/arhiveaza')
    await userEvent.click(screen.getByRole('button', { name: 'Activează' }))
    expect(await screen.findByRole('cell', { name: 'Disponibil' })).toBeVisible()
    expectCatalogueRefetch('PUT', '/abonamente/1/activeaza')
    expect(within(screen.getByRole('table')).getAllByRole('row')).toHaveLength(2)
  })
  it('reuses the edit request key after a Stripe synchronization failure', async () => {
    const operationIds = []
    server.on('PUT', '/abonamente/1', (config, data) => {
      operationIds.push(config.headers.get('Idempotency-Key'))
      if (operationIds.length === 1) return reply(config, { error: 'STRIPE_OFFER_UPDATE_FAILED' }, 502)
      catalog[0] = { ...catalog[0], ...data }
      return reply(config, catalog[0])
    })
    admin(); await userEvent.click(await screen.findByRole('button', { name: 'Editează' }))
    await userEvent.clear(screen.getByLabelText('Denumire'))
    await userEvent.type(screen.getByLabelText('Denumire'), 'Updated Stripe offer')
    const save = screen.getByRole('button', { name: 'Salvează modificările' })
    await userEvent.click(save)
    expect(await screen.findByRole('alert')).toHaveTextContent('Modificarea nu a fost confirmată de Stripe')
    expect(screen.getByLabelText('Denumire')).toHaveValue('Updated Stripe offer')
    await userEvent.click(save)
    expect(await screen.findByRole('cell', { name: 'Updated Stripe offer' })).toBeVisible()
    expect(operationIds).toHaveLength(2)
    expect(operationIds[0]).toBeTruthy()
    expect(operationIds[1]).toBe(operationIds[0])
  })
  it('shows administrator server validation failures without losing the form', async () => {
    server.on('POST', '/abonamente', config => reply(config, { error: 'INVALID_REQUEST' }, 400))
    admin(); await fillOffer(); await userEvent.click(screen.getByRole('button', { name: 'Creează oferta' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Verifică datele introduse')
    expect(screen.getByLabelText('Denumire')).toHaveValue('Exact offer')
    await waitFor(() => expect(screen.getByRole('button', { name: 'Creează oferta' })).toBeEnabled())
  })

  it('keeps the offer and its operation key on a Stripe failure and suppresses duplicate submits', async () => {
    const first = deferred()
    const operationIds = []
    server.on('POST', '/abonamente', async (config, data) => {
      operationIds.push(config.headers.get('Idempotency-Key'))
      if (operationIds.length === 1) {
        await first.promise
        return reply(config, { error: 'STRIPE_PROVISIONING_FAILED' }, 502)
      }
      const saved = { ...data, id: 2, esteActiv: true, disponibil: true }
      catalog = [...catalog, saved]
      return reply(config, saved)
    })
    admin(); await fillOffer()
    const submit = screen.getByRole('button', { name: 'Creează oferta' })
    await userEvent.dblClick(submit)
    expect(submit).toBeDisabled()
    expect(operationIds).toHaveLength(1)
    await act(async () => first.resolve())
    expect(await screen.findByRole('alert')).toHaveTextContent('Oferta nu a fost publicată')
    expect(screen.getByLabelText('Denumire')).toHaveValue('Exact offer')
    expect(submit).toBeEnabled()
    await userEvent.click(submit)
    expect(await screen.findByRole('cell', { name: 'Exact offer' })).toBeVisible()
    expect(operationIds[0]).toMatch(/^[0-9a-f-]{36}$/)
    expect(operationIds).toEqual([operationIds[0], operationIds[0]])
  })
})
