import { act, cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { MemoryRouter, useLocation, useNavigate } from 'react-router'
import App from '../../App'
import { accounts, deferred, mockApi, reply } from '../../test/mockApi'
import { navigation } from './navigation'

function HistoryProbe() {
  const { pathname } = useLocation()
  const navigate = useNavigate()
  return <><output data-testid="location">{pathname}</output>
    <button onClick={() => navigate(-1)}>History back</button><button onClick={() => navigate(1)}>History forward</button></>
}
const mount = path => render(<MemoryRouter initialEntries={[path]}><HistoryProbe /><App /></MemoryRouter>)
const at = path => waitFor(() => expect(screen.getByTestId('location')).toHaveTextContent(new RegExp('^'+path+'$')))
const inventory = [
  [null, '/login', 'Autentificare'], [null, '/signup', 'Creează cont nou'],
  ['CLIENT', '/member/dashboard', 'Bun venit, Member Example!'],
  ['CLIENT', '/member/profile', 'Profilul meu'], ['CLIENT', '/member/membership', 'Abonamentul meu'],
  ['CLIENT', '/member/classes', 'Program clase'], ['CLIENT', '/member/bookings', 'Rezervările mele'],
  ['CLIENT', '/member/trainers', 'Echipa de antrenori'], ['CLIENT', '/member/workout', 'Planul meu de antrenament'],
  ['ANTRENOR', '/trainer/dashboard', 'Bun venit, Trainer Example!'],
  ['ANTRENOR', '/trainer/clients', 'Clienții mei'], ['ANTRENOR', '/trainer/plans', 'Planuri de antrenament'],
  ['ANTRENOR', '/trainer/classes', 'Gestionare clase'],
  ['ADMIN', '/admin/dashboard', 'Panou administrativ'], ['ADMIN', '/admin/users', 'Management utilizatori'],
  ['ADMIN', '/admin/subscriptions', 'Gestionare abonamente'], ['ADMIN', '/admin/notifications', 'Configurare notificări'],
  ['ADMIN', '/admin/reports', 'Rapoarte financiare'],
]

describe('real provider, URL routes and shared layouts', () => {
  let server
  beforeEach(() => { server = mockApi() })
  afterEach(() => { cleanup(); server.restore() })

  it.each(inventory)('preserves %s page at %s', async (role, path, heading) => {
    server.setAccount(role ? accounts[role] : null); mount(path)
    expect(await screen.findByRole('heading', { name: heading, exact: true })).toBeVisible()
    await at(path)
    if (role) expect(screen.getAllByRole('navigation', { name: 'Navigare principală' })).toHaveLength(1)
  })

  it.each(['CLIENT', 'ANTRENOR', 'ADMIN'])('shows only %s navigation with the active URL', async role => {
    server.setAccount(accounts[role]); const links = navigation[role]; mount(links[0].path)
    const nav = await screen.findByRole('navigation', { name: 'Navigare principală' })
    expect(within(nav).getAllByRole('link')).toHaveLength(links.length)
    expect(within(nav).getByRole('link', { name: links[0].label })).toHaveAttribute('aria-current', 'page')
    await userEvent.click(within(nav).getByRole('link', { name: links[1].label }))
    await at(links[1].path)
    expect(within(nav).getByRole('link', { name: links[1].label })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByLabelText('Contul curent')).toHaveTextContent(accounts[role].nume)
  })

  it.each([
    ['CLIENT', '/trainer/clients'], ['CLIENT', '/admin/subscriptions'],
    ['ANTRENOR', '/member/profile'], ['ANTRENOR', '/admin/subscriptions'],
    ['ADMIN', '/member/profile'], ['ADMIN', '/trainer/clients'],
  ])('denies %s navigation to %s', async (role, path) => {
    server.setAccount(accounts[role]); mount(path)
    expect(await screen.findByRole('heading', { name: 'Acces interzis' })).toBeVisible()
    await at('/forbidden')
    await userEvent.click(screen.getByRole('link', { name: 'Înapoi la tabloul de bord' }))
    await at(navigation[role][0].path)
  })

  it.each(['/member/profile', '/trainer/clients', '/admin/users'])('redirects anonymous %s access to login', async path => {
    mount(path); expect(await screen.findByRole('heading', { name: 'Autentificare' })).toBeVisible(); await at('/login')
    expect(screen.queryByRole('navigation')).not.toBeInTheDocument()
  })

  it('does not flash protected contents during account initialization', async () => {
    const pending = deferred()
    server.on('GET', '/auth/me', async config => reply(config, await pending.promise))
    mount('/member/profile')
    expect(screen.getByText('Se verifică sesiunea...')).toHaveAttribute('role', 'status')
    expect(screen.queryByRole('heading', { name: 'Profilul meu' })).not.toBeInTheDocument()
    expect(screen.queryByRole('navigation')).not.toBeInTheDocument()
    await act(async () => pending.resolve(accounts.CLIENT))
    expect(await screen.findByRole('heading', { name: 'Profilul meu' })).toBeVisible(); await at('/member/profile')
  })

  it.each(['CLIENT', 'ANTRENOR', 'ADMIN'])('redirects authenticated %s public-only pages to its dashboard', async role => {
    server.setAccount(accounts[role]); mount('/signup'); await at(navigation[role][0].path)
    expect(screen.queryByRole('heading', { name: 'Creează cont nou' })).not.toBeInTheDocument()
  })

  it.each([null, 'CLIENT', 'ANTRENOR', 'ADMIN'])('handles the root for %s without caller-controlled return destinations', async role => {
    server.setAccount(role ? accounts[role] : null); mount('/?returnTo=https://example.test/unsafe')
    await at(role ? navigation[role][0].path : '/login')
  })

  it('preserves profile onboarding after successful public registration', async () => {
    mount('/signup'); await screen.findByRole('heading', { name: 'Creează cont nou' })
    const password = crypto.randomUUID()
    await userEvent.type(screen.getByLabelText('Nume complet'), 'New Onboard Member')
    await userEvent.type(screen.getByLabelText('Email'), 'onboard@example.test')
    await userEvent.type(screen.getByLabelText('Parolă', { exact: true }), password)
    await userEvent.type(screen.getByLabelText('Confirmă parola'), password)
    await userEvent.click(screen.getByRole('button', { name: 'Creează cont', exact: true }))
    await at('/member/profile')
    expect(await screen.findByRole('heading', { name: 'Profilul meu' })).toBeVisible()
    expect(screen.getByLabelText('Nume complet')).toHaveValue('New Onboard Member')
  })

  it('synchronizes profile edits with the sidebar and dashboard through context', async () => {
    server.setAccount(accounts.CLIENT); mount('/member/profile')
    await screen.findByRole('heading', { name: 'Profilul meu' })
    await userEvent.clear(screen.getByLabelText('Nume complet')); await userEvent.type(screen.getByLabelText('Nume complet'), 'Shared Updated Member')
    await userEvent.clear(screen.getByLabelText('Greutate (kg)')); await userEvent.type(screen.getByLabelText('Greutate (kg)'), '73.5')
    await userEvent.click(screen.getByRole('button', { name: 'Salvează modificări' }))
    await waitFor(() => expect(screen.getByLabelText('Contul curent')).toHaveTextContent('Shared Updated Member'))
    await userEvent.click(screen.getByRole('link', { name: 'Tablou de bord' }))
    expect(await screen.findByRole('heading', { name: 'Bun venit, Shared Updated Member!' })).toBeVisible()
    expect(screen.getByText('73.5 kg')).toBeVisible()
  })

  it('supports back/forward navigation and guards history after shared logout', async () => {
    server.setAccount(accounts.CLIENT); mount('/member/profile')
    await screen.findByRole('heading', { name: 'Profilul meu' })
    await userEvent.click(screen.getByRole('link', { name: 'Rezervările mele' })); await at('/member/bookings')
    await userEvent.click(screen.getByText('History back')); await at('/member/profile')
    await userEvent.click(screen.getByText('History forward')); await at('/member/bookings')
    await userEvent.click(screen.getByRole('button', { name: 'Deconectare' })); await at('/login')
    await userEvent.click(screen.getByText('History back')); await at('/login')
    expect(screen.queryByRole('navigation')).not.toBeInTheDocument()
    expect(screen.queryByText(accounts.CLIENT.nume)).not.toBeInTheDocument()
  })

  it('shows unknown routes with an appropriate return link', async () => {
    mount('/not-implemented'); expect(await screen.findByRole('heading', { name: 'Pagina nu a fost găsită' })).toBeVisible()
    expect(screen.getByRole('link', { name: 'Autentificare' })).toHaveAttribute('href', '/login')
  })

  it('clearly labels the existing mock administrator pages', async () => {
    server.setAccount(accounts.ADMIN); mount('/admin/notifications')
    expect(await screen.findByText(/Pagină demonstrativă/)).toBeVisible()
    await userEvent.click(screen.getByRole('link', { name: 'Abonamente' }))
    expect(await screen.findByRole('heading', { name: 'Gestionare abonamente' })).toBeVisible()
    expect(screen.queryByText(/Pagină demonstrativă/)).not.toBeInTheDocument()
  })

  it('separates a failed dataset from a successful empty result and supports retry', async () => {
    server.setAccount(accounts.CLIENT)
    server.on('GET', '/rezervari/user/3', () => { throw new Error('Controlled offline') })
    mount('/member/bookings')
    expect(await screen.findByRole('alert')).toHaveTextContent('Datele nu au putut fi încărcate')
    expect(screen.queryByText('Nu ai rezervări viitoare.')).not.toBeInTheDocument()
    server.on('GET', '/rezervari/user/3', config => reply(config, []))
    await userEvent.click(screen.getByRole('button', { name: 'Reîncearcă' }))
    expect(await screen.findByText('Nu ai rezervări viitoare.')).toBeVisible()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('recovers an unavailable authentication backend without prematurely redirecting to login', async () => {
    server.on('GET', '/auth/me', () => { throw new Error('Controlled offline') })
    mount('/member/profile')
    expect(await screen.findByRole('alert')).toHaveTextContent('Sesiunea nu a putut fi verificată')
    await at('/member/profile')
    server.on('GET', '/auth/me', config => reply(config, accounts.CLIENT))
    await userEvent.click(screen.getByRole('button', { name: 'Reîncearcă' }))
    expect(await screen.findByRole('heading', { name: 'Profilul meu' })).toBeVisible(); await at('/member/profile')
  })
})
