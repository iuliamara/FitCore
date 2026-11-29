import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import api, { subscribeToApiEvents } from '../../api'
import { deferred, mockApi, reply } from './mockApi'

describe('single Axios client security behavior', () => {
  let server
  beforeEach(() => { server = mockApi() })
  afterEach(() => server.restore())

  it('renews only a CSRF failure and retries the mutation once', async () => {
    let calls = 0
    server.on('POST', '/mutation', config => reply(config, ++calls === 1 ? { error: 'CSRF_INVALID' } : { ok: true }, calls === 1 ? 403 : 200))
    expect((await api.post('/mutation', { value: 1 })).data).toEqual({ ok: true })
    expect(calls).toBe(2)
    expect(server.requests.filter(request => request.path === '/api/auth/csrf')).toHaveLength(2)
  })

  it('never loops on a second CSRF failure', async () => {
    server.on('POST', '/mutation', config => reply(config, { error: 'CSRF_INVALID' }, 403))
    await expect(api.post('/mutation', {})).rejects.toMatchObject({ response: { status: 403 } })
    expect(server.requests.filter(request => request.path === '/mutation')).toHaveLength(2)
  })

  it.each([400, 403, 409, 500])('does not retry an ordinary failed %i mutation', async status => {
    server.on('POST', '/mutation', config => reply(config, { error: status === 403 ? 'ACCESS_DENIED' : 'INVALID_REQUEST' }, status))
    await expect(api.post('/mutation', {})).rejects.toMatchObject({ response: { status } })
    expect(server.requests.filter(request => request.path === '/mutation')).toHaveLength(1)
  })

  it('removes event listeners on unsubscribe', async () => {
    let calls = 0
    const unsubscribe = subscribeToApiEvents(() => calls++)
    server.on('GET', '/protected', config => reply(config, { error: 'ACCESS_DENIED' }, 403))
    await api.get('/protected').catch(() => {})
    unsubscribe()
    await api.get('/protected').catch(() => {})
    expect(calls).toBe(1)
  })

  it('does not publish cancellation as an authentication failure', async () => {
    let calls = 0
    const unsubscribe = subscribeToApiEvents(() => calls++)
    const pending = deferred(), controller = new AbortController()
    server.on('GET', '/protected', async config => { await pending.promise; return reply(config, { error: 'UNAUTHENTICATED' }, 401) })
    const request = api.get('/protected', { signal: controller.signal }).catch(error => error)
    await Promise.resolve(); controller.abort(); pending.resolve()
    await request; unsubscribe()
    expect(calls).toBe(0)
  })
})
