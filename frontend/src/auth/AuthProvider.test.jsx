import { StrictMode, useState } from 'react'
import { act, cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import AuthProvider from './AuthProvider'
import { useAuth } from './useAuth'
import api from '../../api'
import { accounts, deferred, mockApi, reply } from '../test/mockApi'

const password = crypto.randomUUID()
function Probe() {
  const auth = useAuth()
  const [failure, setFailure] = useState('')
  const run = operation => operation().catch(error => setFailure(error.name))
  return <>
    <output data-testid="status">{auth.status}</output>
    <output data-testid="account">{auth.account?.nume || ''}</output>
    <output data-testid="notice">{auth.notice}</output>
    <output data-testid="failure">{failure}</output>
    <button onClick={() => run(() => auth.login(accounts.CLIENT.email, password))}>Login member</button>
    <button onClick={() => run(() => auth.login(accounts.ANTRENOR.email, password))}>Login trainer</button>
    <button onClick={() => run(() => auth.register({ nume: 'New Member', email: 'new@example.test', password }))}>Register</button>
    <button onClick={() => run(auth.logout)}>Logout</button>
    <button onClick={() => run(auth.refreshAccount)}>Refresh</button>
    <button onClick={() => run(() => auth.updateProfile({ nume: 'Updated Member', greutate: 73.5, inaltime: 177, obiectiv: 'masa' }))}>Profile</button>
    <button onClick={() => run(() => api.get('/protected-test'))}>Protected request</button>
  </>
}
const mount = (strict = false) => render(strict ? <StrictMode><AuthProvider><Probe /></AuthProvider></StrictMode> : <AuthProvider><Probe /></AuthProvider>)
const expectStatus = status => waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent(status))

describe('AuthProvider with actual Axios event integration', () => {
  let server
  beforeEach(() => { server = mockApi() })
  afterEach(() => { cleanup(); server.restore() })

  it('keeps initialization distinct from authenticated state until /me resolves', async () => {
    const pending = deferred()
    server.on('GET', '/auth/me', async config => reply(config, await pending.promise))
    mount()
    expect(screen.getByTestId('status')).toHaveTextContent('loading')
    expect(screen.getByTestId('account')).toBeEmptyDOMElement()
    await act(async () => pending.resolve(accounts.CLIENT))
    await expectStatus('authenticated')
    expect(screen.getByTestId('account')).toHaveTextContent(accounts.CLIENT.nume)
  })

  it('treats initial 401 as anonymous without claiming a network error or expired known session', async () => {
    mount(); await expectStatus('anonymous')
    expect(screen.getByTestId('notice')).toBeEmptyDOMElement()
    expect(screen.getByTestId('account')).toBeEmptyDOMElement()
  })

  it('distinguishes a network initialization error and can recover using /me', async () => {
    server.on('GET', '/auth/me', () => { throw new Error('Controlled offline') })
    mount(); await expectStatus('error')
    server.on('GET', '/auth/me', config => reply(config, accounts.CLIENT))
    await userEvent.click(screen.getByText('Refresh'))
    await expectStatus('authenticated')
  })

  it('uses server login identity, renews CSRF and never writes browser account storage', async () => {
    localStorage.setItem('user', '{"rol":"ADMIN","parola":"legacy-sentinel"}')
    sessionStorage.setItem('userId', '999')
    mount(); await expectStatus('anonymous')
    await userEvent.click(screen.getByText('Login member')); await expectStatus('authenticated')
    expect(screen.getByTestId('account')).toHaveTextContent(accounts.CLIENT.nume)
    expect(localStorage.length).toBe(0); expect(sessionStorage.length).toBe(0)
    const login = server.requests.find(request => request.path === '/auth/login')
    expect(Object.keys(login.body).sort()).toEqual(['email', 'password'])
    expect(login.config.headers['X-CSRF-TOKEN']).toBe('test-csrf-value')
    await userEvent.click(screen.getByText('Logout')); await expectStatus('anonymous')
    expect(server.requests.filter(request => request.path === '/api/auth/csrf')).toHaveLength(2)
  })

  it('registers a client session and synchronizes profile changes into the sole account state', async () => {
    mount(); await expectStatus('anonymous')
    await userEvent.click(screen.getByText('Register')); await expectStatus('authenticated')
    expect(screen.getByTestId('account')).toHaveTextContent('New Member')
    await userEvent.click(screen.getByText('Profile'))
    await waitFor(() => expect(screen.getByTestId('account')).toHaveTextContent('Updated Member'))
    expect(Object.keys(server.requests.find(request => request.path === '/auth/update-profile').body).sort())
      .toEqual(['greutate', 'inaltime', 'nume', 'obiectiv'])
  })

  it('clears account state after confirmed logout', async () => {
    server.setAccount(accounts.CLIENT); mount(); await expectStatus('authenticated')
    await userEvent.click(screen.getByText('Logout')); await expectStatus('anonymous')
    expect(screen.getByTestId('account')).toBeEmptyDOMElement()
    expect(server.requests.filter(request => request.path === '/auth/logout')).toHaveLength(1)
  })

  it('retains the account if logout fails because the backend is unavailable', async () => {
    server.setAccount(accounts.CLIENT)
    server.on('POST', '/auth/logout', () => { throw new Error('Controlled offline') })
    mount(); await expectStatus('authenticated')
    await userEvent.click(screen.getByText('Logout'))
    await waitFor(() => expect(screen.getByTestId('notice')).toHaveTextContent('Deconectarea nu a reușit'))
    expect(screen.getByTestId('status')).toHaveTextContent('authenticated')
    expect(screen.getByTestId('account')).toHaveTextContent(accounts.CLIENT.nume)
  })

  it('invalidates a confirmed 401 while an ordinary 403 retains the authenticated account', async () => {
    server.setAccount(accounts.CLIENT)
    server.on('GET', '/protected-test', config => reply(config, { error: 'ACCESS_DENIED' }, 403))
    mount(); await expectStatus('authenticated')
    await userEvent.click(screen.getByText('Protected request'))
    await waitFor(() => expect(screen.getByTestId('notice')).toHaveTextContent('Nu ai permisiunea'))
    expect(screen.getByTestId('status')).toHaveTextContent('authenticated')
    server.on('GET', '/protected-test', config => reply(config, { error: 'UNAUTHENTICATED' }, 401))
    await userEvent.click(screen.getByText('Protected request')); await expectStatus('anonymous')
    expect(screen.getByTestId('account')).toBeEmptyDOMElement()
  })

  it('does not treat a network failure during account refresh as logout', async () => {
    server.setAccount(accounts.CLIENT); mount(); await expectStatus('authenticated')
    server.on('GET', '/auth/me', () => { throw new Error('Controlled offline') })
    await userEvent.click(screen.getByText('Refresh'))
    await waitFor(() => expect(screen.getByTestId('notice')).toHaveTextContent('Contul nu a putut fi reîmprospătat'))
    expect(screen.getByTestId('account')).toHaveTextContent(accounts.CLIENT.nume)
  })

  it('ignores an old initialization response after logout was requested', async () => {
    const old = deferred(), logout = deferred()
    server.on('GET', '/auth/me', async config => reply(config, await old.promise))
    server.on('POST', '/auth/logout', async config => { await logout.promise; return reply(config, null, 204) })
    mount()
    await waitFor(() => expect(server.requests.some(request => request.path === '/auth/me')).toBe(true))
    await userEvent.click(screen.getByText('Logout'))
    await act(async () => old.resolve(accounts.CLIENT))
    await waitFor(() => expect(server.requests.some(request => request.path === '/auth/logout')).toBe(true))
    expect(screen.getByTestId('account')).toBeEmptyDOMElement()
    await act(async () => logout.resolve()); await expectStatus('anonymous')
  })

  it('serializes login/logout/account switching so a late login cannot restore the first account', async () => {
    const first = deferred()
    server.on('POST', '/auth/login', async (config, body) => {
      if (body.email === accounts.CLIENT.email) await first.promise
      return reply(config, body.email === accounts.CLIENT.email ? accounts.CLIENT : accounts.ANTRENOR)
    })
    mount(); await expectStatus('anonymous')
    await userEvent.click(screen.getByText('Login member'))
    await waitFor(() => expect(server.requests.some(request => request.path === '/auth/login')).toBe(true))
    await userEvent.click(screen.getByText('Logout'))
    await userEvent.click(screen.getByText('Login trainer'))
    await act(async () => first.resolve())
    await waitFor(() => expect(screen.getByTestId('account')).toHaveTextContent(accounts.ANTRENOR.nume))
    expect(server.requests.filter(request => ['/auth/login', '/auth/logout'].includes(request.path)).map(request => request.path))
      .toEqual(['/auth/login', '/auth/logout', '/auth/login'])
  })

  it('does not let a stale 401 from the previous account invalidate a new session', async () => {
    const old = deferred()
    server.setAccount(accounts.CLIENT)
    server.on('GET', '/protected-test', async config => { await old.promise; return reply(config, { error: 'UNAUTHENTICATED' }, 401) })
    mount(); await expectStatus('authenticated')
    await userEvent.click(screen.getByText('Protected request'))
    await waitFor(() => expect(server.requests.some(request => request.path === '/protected-test')).toBe(true))
    await userEvent.click(screen.getByText('Logout')); await expectStatus('anonymous')
    await userEvent.click(screen.getByText('Login trainer'))
    await waitFor(() => expect(screen.getByTestId('account')).toHaveTextContent(accounts.ANTRENOR.nume))
    await act(async () => old.resolve())
    expect(screen.getByTestId('status')).toHaveTextContent('authenticated')
  })

  it('cleans up initialization and event subscriptions under StrictMode', async () => {
    server.setAccount(accounts.CLIENT); mount(true); await expectStatus('authenticated')
    await userEvent.click(screen.getByText('Logout')); await expectStatus('anonymous')
    expect(server.requests.filter(request => request.path === '/auth/logout')).toHaveLength(1)
  })
})
