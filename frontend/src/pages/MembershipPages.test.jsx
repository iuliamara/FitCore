import { act, cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { MemoryRouter } from 'react-router'
import App from '../App'
import { accounts, deferred, mockApi, reply } from '../test/mockApi'

const offer = { id: 1, denumire: 'Configurable offer', pretBani: 1999, moneda: 'RON', durataZile: 30, beneficii: 'Descriere liberă',
  entitlements: ['GYM_ACCESS', 'GROUP_CLASS_BOOKING'], esteActiv: true, disponibil: true, necesitaRevizuire: false }
const period = () => ({ id: 11, tip: { ...offer }, dataActivare: '2031-04-05T12:00:00Z', dataExpirare: '2031-05-05T12:00:00Z',
  esteActiv: true, validitate: 'ACTIVE', stare: 'OPEN', sursa: 'LOCAL_SIMULATION', termeni: 'CAPTURED', predecessorId: null })
const mount = (route = '/member/membership') => render(<MemoryRouter initialEntries={[route]}><App /></MemoryRouter>)

describe('membership pages with the actual provider, routes and API client', () => {
  let server, current, history, catalog, enabled, reason
  beforeEach(() => {
    server = mockApi(accounts.CLIENT); current = null; history = []; catalog = [{ ...offer }]; enabled = true; reason = 'MEMBERSHIP_REQUIRED'
    server.on('GET', '/abonamente/tipuri', config => reply(config, catalog))
    server.on('GET', '/abonamente/client/3/activ', config => reply(config, current, current ? 200 : 204))
    server.on('GET', '/abonamente/client/3/istoric', config => reply(config, history))
    server.on('GET', '/abonamente/client/3/eligibilitate', config => reply(config, { valid: Boolean(current), membershipId: current?.id,
      entitlements: current?.tip.entitlements || [], reason, evaluatedAt: '2031-04-05T12:00:00Z', localSimulationEnabled: enabled }))
  })
  afterEach(() => { cleanup(); server.restore() })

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
  it('shows expiration and preserves membership history without claiming current benefits', async () => {
    history = [{ ...period(), esteActiv: false, validitate: 'EXPIRED', dataActivare: '2031-03-01T12:00:00Z', dataExpirare: '2031-04-01T12:00:00Z' }]
    reason = 'MEMBERSHIP_EXPIRED'; mount()
    expect(await screen.findByText(/Abonamentul a expirat. Beneficiile restricționate/)).toBeVisible()
    expect(screen.getByRole('cell', { name: 'Expirat' })).toBeVisible()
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
  it('acquires through the explicit local route with only the server offer target', async () => {
    server.on('POST', '/abonamente/local/acquire', config => { current = period(); history = [current]; return reply(config, current, 201) })
    mount(); await userEvent.click(await screen.findByRole('button', { name: 'Simulează activarea' }))
    expect(await screen.findByText('Abonamentul a fost activat în simularea locală. Nu s-a efectuat o plată.')).toBeVisible()
    expect(server.requests.find(request => request.path === '/abonamente/local/acquire').body).toEqual({ tipId: 1 })
    expect(screen.getByRole('cell', { name: 'Activ' })).toBeVisible()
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
    expect(screen.getByRole('cell', { name: 'Programat' })).toBeVisible()
    expect(screen.getByRole('button', { name: 'Simulează reînnoirea' })).toBeDisabled()
    expect(server.requests.find(request => request.path === '/abonamente/local/renew').body).toEqual({ membershipId: 11 })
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
    expect(screen.getByText('Planuri generale')).toBeVisible()
    expect(screen.getByLabelText('Contul curent')).toHaveTextContent(accounts.CLIENT.nume)
  })
  it('shows trainer-request entitlement denial as business feedback', async () => {
    server.on('GET', '/utilizatori/antrenori', config => reply(config, [{ id: 1, nume: 'Synthetic Trainer', specializare: 'Fitness' }]))
    server.on('POST', '/colaborari/solicita', config => reply(config, { error: 'ENTITLEMENT_REQUIRED' }, 422))
    mount('/member/trainers')
    await userEvent.click(await screen.findByRole('button', { name: 'Solicită' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Abonamentul curent nu include acest serviciu')
    expect(screen.getByLabelText('Contul curent')).toHaveTextContent(accounts.CLIENT.nume)
  })

  const admin = () => { server.setAccount(accounts.ADMIN); mount('/admin/subscriptions') }
  async function fillOffer() {
    await userEvent.click(await screen.findByRole('button', { name: '+ Adaugă tip nou' }))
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
  })
  it('rejects an offer without configured entitlements', async () => {
    admin(); await fillOffer(); await userEvent.click(screen.getByLabelText('Rezervări clase de grup'))
    await userEvent.click(screen.getByRole('button', { name: 'Creează oferta' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Selectează cel puțin un beneficiu structurat')
  })
  it('edits supported terms and explains future acquisition scope', async () => {
    server.on('PUT', '/abonamente/1', (config, data) => { catalog = [{ ...catalog[0], ...data }]; return reply(config, catalog[0]) })
    admin(); await userEvent.click(await screen.findByRole('button', { name: 'Editează' }))
    expect(screen.getByLabelText('Preț (RON)')).toHaveValue('19.99')
    await userEvent.clear(screen.getByLabelText('Preț (RON)')); await userEvent.type(screen.getByLabelText('Preț (RON)'), '20.01')
    await userEvent.click(screen.getByRole('button', { name: 'Salvează modificările' }))
    expect(await screen.findByText('20,01 RON')).toBeVisible()
    expect(screen.getByText(/Modificările ofertelor se aplică achizițiilor viitoare/)).toBeVisible()
  })
  it('archives and reactivates offers without deleting them', async () => {
    server.on('PUT', '/abonamente/1/arhiveaza', config => { catalog[0] = { ...catalog[0], esteActiv: false, disponibil: false }; return reply(config, catalog[0]) })
    server.on('PUT', '/abonamente/1/activeaza', config => { catalog[0] = { ...catalog[0], esteActiv: true, disponibil: true }; return reply(config, catalog[0]) })
    admin(); await userEvent.click(await screen.findByRole('button', { name: 'Arhivează' }))
    expect(await screen.findByRole('cell', { name: 'Arhivat' })).toBeVisible()
    await userEvent.click(screen.getByRole('button', { name: 'Activează' }))
    expect(await screen.findByRole('cell', { name: 'Disponibil' })).toBeVisible()
    expect(within(screen.getByRole('table')).getAllByRole('row')).toHaveLength(2)
  })
  it('shows administrator server validation failures without losing the form', async () => {
    server.on('POST', '/abonamente', config => reply(config, { error: 'INVALID_REQUEST' }, 400))
    admin(); await fillOffer(); await userEvent.click(screen.getByRole('button', { name: 'Creează oferta' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Verifică datele introduse')
    expect(screen.getByLabelText('Denumire')).toHaveValue('Exact offer')
    await waitFor(() => expect(screen.getByRole('button', { name: 'Creează oferta' })).toBeEnabled())
  })
})
