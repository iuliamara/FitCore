import { act, cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import App from '../App'
import { AuthContext } from '../auth/AuthContext'
import Schedule from './Schedule'
import { accounts, deferred, mockApi, reply } from '../test/mockApi'

let server, streams
beforeEach(() => {
  server = mockApi(accounts.CLIENT)
  streams = []
  vi.stubGlobal('EventSource', vi.fn(function () {
    const stream = Object.assign(new EventTarget(), { close: vi.fn() })
    streams.push(stream)
    return stream
  }))
})
afterEach(() => { cleanup(); server.restore(); vi.unstubAllGlobals() })
const emit = async name => act(async () => streams.forEach(stream => stream.dispatchEvent(new Event(name))))
const today = () => {
  const date = new Date()
  date.setHours(12, 0, 0, 0)
  return date.toISOString()
}
const group = () => ({ id: 21, tip: 'Remote class', dataOra: today(), capacitateMaxima: 2, locuriDisponibile: 2, trainerId: 1 })
const mount = path => render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)

it('synchronizes availability between two member views after booking and cancellation', async () => {
  const sharedClass = group()
  let booking = null
  server.on('GET', '/clase', config => reply(config, [{ ...sharedClass }]))
  server.on('GET', '/rezervari/user/3', config => reply(config, booking ? [booking] : []))
  server.on('GET', '/rezervari/user/4', config => reply(config, []))
  server.on('POST', '/rezervari', config => {
    sharedClass.locuriDisponibile--
    booking = { id: 51, clasa: { ...sharedClass }, status: 'activ' }
    streams.forEach(stream => stream.dispatchEvent(new Event('classes-changed')))
    return reply(config, booking)
  })
  const memberView = (id, label) => <section aria-label={label}>
    <AuthContext.Provider value={{ account: { ...accounts.CLIENT, id }, authenticated: true }}>
      <MemoryRouter><Schedule /></MemoryRouter>
    </AuthContext.Provider>
  </section>
  render(<>{memberView(3, 'First member')}{memberView(4, 'Second member')}</>)
  const first = within(screen.getByRole('region', { name: 'First member' }))
  const second = within(screen.getByRole('region', { name: 'Second member' }))
  await second.findByText('2/2', { exact: true })
  await userEvent.click(await first.findByRole('button', { name: 'Rezervă' }))
  expect(await second.findByText('1/2', { exact: true })).toBeVisible()
  expect(first.getByRole('button', { name: /Rezervat/ })).toBeDisabled()
  expect(second.getByRole('button', { name: 'Rezervă' })).toBeEnabled()
  sharedClass.locuriDisponibile++
  booking = null // Cancellation committed in the first member's other tab.
  await emit('classes-changed')
  expect(first.getByRole('button', { name: 'Rezervă' })).toBeEnabled()
  expect(second.getByText('2/2', { exact: true })).toBeVisible()
  expect(streams).toHaveLength(2) // One connection for each isolated account.
})

it('reconciles a delayed reservation response after a newer cross-user event', async () => {
  let sharedClass = group(), bookings = []
  const response = deferred()
  server.on('GET', '/clase', config => reply(config, [{ ...sharedClass }]))
  server.on('GET', '/rezervari/user/3', config => reply(config, bookings))
  server.on('POST', '/rezervari', async config => {
    sharedClass.locuriDisponibile = 1
    const snapshot = { id: 51, clasa: { ...sharedClass }, status: 'activ' }
    bookings = [snapshot]
    await response.promise
    return reply(config, snapshot)
  })
  mount('/member/classes')
  await userEvent.click(await screen.findByRole('button', { name: 'Rezervă' }))
  sharedClass = { ...sharedClass, locuriDisponibile: 0 } // Another member has taken the last seat.
  await emit('classes-changed')
  expect(screen.getByText('0/2', { exact: true })).toBeVisible()
  await act(async () => response.resolve())
  expect(screen.getByText('0/2', { exact: true })).toBeVisible()
  expect(screen.getByRole('button', { name: /Rezervat/ })).toBeDisabled()
})

it.each(['/member/bookings', '/member/dashboard'])(
  'refetches reservations after remote class modification and cancellation on %s', async path => {
    const booking = { id: 51, clasa: group(), status: 'activ' }
    let bookings = [booking]
    server.on('GET', '/rezervari/user/3', config => reply(config, bookings))
    mount(path)
    await screen.findByText('Remote class')
    booking.clasa.tip = 'Rescheduled class'
    await emit('classes-changed')
    expect(screen.getByText('Rescheduled class')).toBeVisible()
    bookings = []
    await emit('classes-changed')
    expect(screen.queryByText('Rescheduled class')).not.toBeInTheDocument()
  },
)

it('refetches member coaching state after creation, acceptance and rejection elsewhere', async () => {
  let current = null, pending = []
  server.on('GET', '/utilizatori/antrenori', config => reply(config, [
    { id: 1, nume: 'First trainer' }, { id: 2, nume: 'Second trainer' },
  ]))
  server.on('GET', '/colaborari/activ/3', config => reply(config, current))
  server.on('GET', '/colaborari/client/3/pending-trainers', config => reply(config, pending))
  mount('/member/trainers')
  await screen.findByText('First trainer')
  pending = [1, 2]
  await emit('coaching-changed')
  expect(screen.getAllByText('Solicitat')).toHaveLength(2)
  current = { trainerId: 2, numeAntrenor: 'Second trainer' }
  pending = [2]
  await emit('coaching-changed')
  expect(screen.getByRole('heading', { name: 'Antrenorul meu' })).toBeVisible()
  expect(screen.queryByText('Solicitat')).not.toBeInTheDocument()
  current = null
  pending = []
  await emit('coaching-changed')
  expect(screen.queryByRole('heading', { name: 'Antrenorul meu' })).not.toBeInTheDocument()
  expect(screen.getAllByRole('button', { name: 'Solicită' })).toHaveLength(2)
})

it.each(['/trainer/clients', '/trainer/dashboard'])(
  'updates requests and active clients when another trainer wins on %s', async path => {
    server.setAccount(accounts.ANTRENOR)
    let pending = [], active = []
    server.on('GET', '/colaborari/trainer/1/pending', config => reply(config, pending))
    server.on('GET', '/colaborari/trainer/1/accepted', config => reply(config, active))
    mount(path)
    await screen.findByText('Nu există solicitări noi.')
    pending = [{ id: 31, clientId: 3, clientName: 'Requesting member' }]
    await emit('coaching-changed')
    expect(screen.getByText('Requesting member')).toBeVisible()
    pending = [] // A competing trainer accepted this member.
    await emit('coaching-changed')
    expect(screen.queryByText('Requesting member')).not.toBeInTheDocument()
    if (path === '/trainer/clients') {
      active = [{ id: 32, clientId: 4, clientName: 'Accepted member' }]
      await emit('coaching-changed')
      expect(screen.getByText('Accepted member')).toBeVisible()
    }
  },
)

it.each(['/trainer/classes', '/trainer/dashboard'])(
  'refetches trainer classes after remote changes on %s', async path => {
    server.setAccount(accounts.ANTRENOR)
    let classes = []
    server.on('GET', '/clase', config => reply(config, classes))
    server.on('GET', '/trainer/1/upcoming-classes', config => reply(config, classes))
    mount(path)
    await screen.findByText(path.endsWith('/classes') ? 'Nu există clase programate.' : 'Nu există clase viitoare.')
    classes = [group()]
    await emit('classes-changed')
    expect(screen.getByText('Remote class')).toBeVisible()
    classes = []
    await emit('classes-changed')
    expect(screen.queryByText('Remote class')).not.toBeInTheDocument()
  },
)

it('refreshes assigned plans and exercises on creation, modification and reconnect', async () => {
  let plan = null
  server.on('GET', '/plans/client/3/active', config => reply(config, plan || { message: 'No plan' }))
  mount('/member/workout')
  await screen.findByText(/Nu ai un plan activ/)
  plan = { id: 41, status: 'Activ', tipPlan: 'Remote plan', exercitii: [{ id: 1, nume: 'Remote squat', serii: 3, repetari: 10 }] }
  await emit('plan-changed')
  expect(screen.getByText('Remote squat')).toBeVisible()
  plan.exercitii[0].nume = 'Modified exercise'
  await emit('plan-changed')
  expect(screen.getByText('Modified exercise')).toBeVisible()
  plan.tipPlan = 'Offline change'
  await emit('open')
  expect(screen.getByText('Plan activ: Offline change')).toBeVisible()
})

it('updates trainer plan summaries and eligible clients from scoped events', async () => {
  server.setAccount(accounts.ANTRENOR)
  let clients = [], plans = []
  server.on('GET', '/colaborari/trainer/1/accepted', config => reply(config, clients))
  server.on('GET', '/plans/trainer/1', config => reply(config, plans))
  mount('/trainer/plans')
  await screen.findByText('Nu există planuri create încă.')
  clients = [{ id: 31, clientId: 3, clientName: 'Assigned member' }]
  await emit('coaching-changed')
  expect(screen.getByRole('option', { name: 'Assigned member' })).toBeVisible()
  plans = [{ id: 41, clientId: 3, clientName: 'Assigned member', tipPlan: 'Remote training', exercitiiCount: 2, status: 'Activ' }]
  await emit('plan-changed')
  expect(screen.getByRole('cell', { name: 'Remote training' })).toBeVisible()
})

it('coalesces class bursts during an in-flight read and ignores unrelated invalidations', async () => {
  let classes = [group()]
  server.on('GET', '/clase', config => reply(config, classes))
  mount('/member/classes')
  await screen.findByText('Remote class')
  const reads = () => server.requests.filter(request => request.path === '/clase')
  await emit('coaching-changed')
  expect(reads()).toHaveLength(1)
  const pending = deferred()
  let updates = 0
  server.on('GET', '/clase', async config => {
    if (++updates === 1) { await pending.promise; return reply(config, classes) }
    return reply(config, [{ ...group(), locuriDisponibile: 0 }])
  })
  await emit('classes-changed')
  await emit('classes-changed')
  await emit('classes-changed')
  expect(reads()).toHaveLength(2)
  await act(async () => pending.resolve())
  expect(screen.getByRole('button', { name: 'Complet' })).toBeDisabled()
  expect(reads()).toHaveLength(3)
  classes = []
})
