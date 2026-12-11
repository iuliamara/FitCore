import { act, cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import App from '../App'
import { accounts, deferred, mockApi, reply } from '../test/mockApi'

let server, stream
const users = [
  { id: 3, nume: 'Active member', email: 'active@example.test', rol: 'CLIENT', membershipStatus: 'ACTIVE', membershipType: 'Purchased VIP', activeClients: null, pendingRequests: null },
  { id: 4, nume: 'Expired member', email: 'expired@example.test', rol: 'CLIENT', membershipStatus: 'EXPIRED', membershipType: 'Full', activeClients: null, pendingRequests: null },
  { id: 5, nume: 'New member', email: 'new@example.test', rol: 'CLIENT', membershipStatus: 'NONE', membershipType: null, activeClients: null, pendingRequests: null },
  { id: 1, nume: 'Registered trainer', email: 'coach@example.test', rol: 'ANTRENOR', membershipStatus: null, membershipType: null, activeClients: 3, pendingRequests: 2 },
  { id: 7, nume: 'Registered admin', email: 'admin@example.test', rol: 'ADMIN', membershipStatus: null, membershipType: null, activeClients: null, pendingRequests: null },
]
const dashboard = { totalUsers: 12, activeMembers: 4, monthlyRevenueBani: 8007, subscriptionsPurchasedThisMonth: 3,
  upcomingClasses: 9, totalTrainers: 2, month: '2031-04', timeZone: 'Europe/Chisinau', currency: 'RON', sandbox: true }
beforeEach(() => {
  server = mockApi(accounts.ADMIN)
  server.on('GET', '/admin/users', config => reply(config, users))
  server.on('GET', '/admin/dashboard', config => reply(config, dashboard))
  stream = Object.assign(new EventTarget(), { close: vi.fn() })
  vi.stubGlobal('EventSource', vi.fn(function () { return stream }))
})
afterEach(() => { cleanup(); server.restore(); vi.unstubAllGlobals() })
const mount = path => render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)
const emit = name => act(async () => stream.dispatchEvent(new Event(name)))
const metric = label => screen.getByText(label).closest('.ops-metric')

it('shows every account role, membership status/type and trainer activity from the backend', async () => {
  mount('/admin/users')
  expect(await screen.findByRole('cell', { name: 'Registered admin' })).toBeVisible()
  expect(screen.getAllByRole('row')).toHaveLength(6)
  expect(screen.getByText('Purchased VIP')).toBeVisible()
  expect(screen.getByText('Activ', { exact: true })).toBeVisible()
  expect(screen.getByText('Expirat', { exact: true })).toBeVisible()
  expect(screen.getByText('Fără abonament', { exact: true })).toBeVisible()
  const trainer = within(screen.getByRole('row', { name: /Registered trainer/ }))
  expect(trainer.getByRole('cell', { name: '3', exact: true })).toBeVisible()
  expect(trainer.getByRole('cell', { name: '2', exact: true })).toBeVisible()
  expect(screen.queryByText(/Pagină demonstrativă/)).not.toBeInTheDocument()
})

it('combines case-insensitive name/email search with role filtering and shows no matches', async () => {
  mount('/admin/users')
  await screen.findByRole('cell', { name: 'Registered admin' })
  const search = screen.getByRole('searchbox', { name: 'Caută după nume sau email' })
  await userEvent.type(search, 'REGISTERED')
  expect(screen.getAllByRole('row')).toHaveLength(3)
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Rol' }), 'ANTRENOR')
  expect(screen.getAllByRole('row')).toHaveLength(2)
  await userEvent.clear(search)
  await userEvent.type(search, 'COACH@')
  expect(screen.getByRole('cell', { name: 'Registered trainer' })).toBeVisible()
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Rol' }), 'ADMIN')
  expect(screen.getByText('Nu există conturi care corespund filtrelor.')).toBeVisible()
  expect(screen.queryByRole('table')).not.toBeInTheDocument()
  expect(server.requests.filter(request => request.path === '/admin/users')).toHaveLength(1)
})

it('distinguishes loading, failed and successful empty account data and retries', async () => {
  const pending = deferred()
  server.on('GET', '/admin/users', async config => { await pending.promise; return reply(config, { error: 'UNAVAILABLE' }, 503) })
  mount('/admin/users')
  expect(await screen.findByText('Se încarcă...')).toBeVisible()
  expect(screen.queryByText('Nu există conturi înregistrate.')).not.toBeInTheDocument()
  await act(async () => pending.resolve())
  expect(await screen.findByRole('alert')).toHaveTextContent('Datele nu au putut fi încărcate')
  server.on('GET', '/admin/users', config => reply(config, []))
  await userEvent.click(screen.getByRole('button', { name: 'Reîncearcă' }))
  expect(await screen.findByText('Nu există conturi înregistrate.')).toBeVisible()
})

it('refreshes accounts after administrator events while retaining the current filters', async () => {
  let current = users
  server.on('GET', '/admin/users', config => reply(config, current))
  mount('/admin/users')
  await screen.findByRole('cell', { name: 'Registered trainer' })
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Rol' }), 'ANTRENOR')
  current = users.map(user => user.rol === 'ANTRENOR' ? { ...user, activeClients: 4, pendingRequests: 1 } : user)
  await emit('admin-changed')
  const trainer = within(screen.getByRole('row', { name: /Registered trainer/ }))
  expect(trainer.getByRole('cell', { name: '4', exact: true })).toBeVisible()
  expect(trainer.getByRole('cell', { name: '1', exact: true })).toBeVisible()
  expect(screen.getByRole('combobox', { name: 'Rol' })).toHaveValue('ANTRENOR')
  expect(screen.queryByRole('cell', { name: 'Registered admin' })).not.toBeInTheDocument()
  expect(EventSource).toHaveBeenCalledTimes(1)
})

it('shows all six dashboard totals and clearly labels verified sandbox revenue and renewals', async () => {
  mount('/admin/dashboard')
  await screen.findByText('80,07 RON')
  expect(metric('Utilizatori înregistrați')).toHaveTextContent('12')
  expect(metric('Membri cu abonament activ')).toHaveTextContent('4')
  expect(metric('Abonamente plătite luna aceasta')).toHaveTextContent('3')
  expect(metric('Clase viitoare')).toHaveTextContent('9')
  expect(metric('Antrenori înregistrați')).toHaveTextContent('2')
  expect(screen.getByRole('heading', { name: 'Venituri verificate · Stripe Sandbox' })).toBeVisible()
  expect(screen.getByText(/Plăți de test Stripe, fără încasări reale/)).toBeVisible()
  expect(screen.getByText(/achizițiile și reînnoirile plătite/)).toBeVisible()
  expect(screen.getByText(/Europe\/Chisinau/)).toBeVisible()
  expect(screen.queryByText(/Pagină demonstrativă/)).not.toBeInTheDocument()
})

it('refreshes dashboard totals on administrator/class events and reconciles on reconnect', async () => {
  let current = dashboard
  server.on('GET', '/admin/dashboard', config => reply(config, current))
  mount('/admin/dashboard')
  await screen.findByText('80,07 RON')
  current = { ...dashboard, monthlyRevenueBani: 10007, totalUsers: 13 }
  await emit('admin-changed')
  expect(screen.getByText('100,07 RON')).toBeVisible()
  current = { ...current, upcomingClasses: 10 }
  await emit('classes-changed')
  expect(metric('Clase viitoare')).toHaveTextContent('10')
  current = { ...current, activeMembers: 5 }
  await emit('open')
  expect(metric('Membri cu abonament activ')).toHaveTextContent('5')
  expect(EventSource).toHaveBeenCalledTimes(1)
})

it('shows dashboard errors without invented totals, retries and renders valid zero revenue', async () => {
  server.on('GET', '/admin/dashboard', config => reply(config, { error: 'UNAVAILABLE' }, 503))
  mount('/admin/dashboard')
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.queryByText('0,00 RON')).not.toBeInTheDocument()
  server.on('GET', '/admin/dashboard', config => reply(config, { ...dashboard, monthlyRevenueBani: 0, subscriptionsPurchasedThisMonth: 0 }))
  await userEvent.click(screen.getByRole('button', { name: 'Reîncearcă' }))
  expect(await screen.findByText('0,00 RON')).toBeVisible()
  expect(screen.getByText('Nu există plăți Stripe verificate în această lună.')).toBeVisible()
})

it.each(['CLIENT', 'ANTRENOR'])('prevents %s from requesting administrator data through the UI', async role => {
  server.setAccount(accounts[role])
  mount('/admin/users')
  await screen.findByRole('heading', { name: 'Acces interzis' })
  expect(server.requests.some(request => request.path.startsWith('/admin/'))).toBe(false)
})
