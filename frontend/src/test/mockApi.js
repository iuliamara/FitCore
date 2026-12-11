import axios, { AxiosError } from 'axios'
import api, { resetSessionTransport } from '../../api'

export const accounts = {
  CLIENT: { id: 3, nume: 'Member Example', email: 'member@example.test', rol: 'CLIENT', greutate: 75, inaltime: 178, obiectiv: 'tonifiere' },
  ANTRENOR: { id: 1, nume: 'Trainer Example', email: 'trainer@example.test', rol: 'ANTRENOR', greutate: null, inaltime: null, obiectiv: null },
  ADMIN: { id: 7, nume: 'Admin Example', email: 'admin@example.test', rol: 'ADMIN', greutate: null, inaltime: null, obiectiv: null },
}
export const deferred = () => {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}
export const reply = (config, data, status = 200) => {
  const response = { config, data, status, statusText: String(status), headers: {} }
  if (status >= 400) throw new AxiosError('Controlled HTTP failure', AxiosError.ERR_BAD_REQUEST, config, {}, response)
  return response
}

// Mock only the HTTP adapter: real Axios interceptors, provider, guards and pages run.
export function mockApi(initialAccount = null) {
  let currentAccount = initialAccount
  const requests = []
  const handlers = new Map()
  const oldApi = api.defaults.adapter
  const oldAxios = axios.defaults.adapter
  resetSessionTransport()
  const adapter = async config => {
    const method = config.method.toUpperCase()
    const path = config.url
    const body = typeof config.data === 'string' ? JSON.parse(config.data) : config.data
    requests.push({ method, path, body, config })
    const custom = handlers.get(method+' '+path)
    if (custom) return custom(config, body)
    if (path === '/api/auth/csrf') return reply(config, { token: 'test-csrf-value', headerName: 'X-CSRF-TOKEN' })
    if (path === '/auth/me') return reply(config, currentAccount || { error: 'UNAUTHENTICATED' }, currentAccount ? 200 : 401)
    if (path === '/auth/login') {
      currentAccount = Object.values(accounts).find(account => account.email === body.email)
      return reply(config, currentAccount || { error: 'INVALID_CREDENTIALS' }, currentAccount ? 200 : 401)
    }
    if (path === '/auth/signup') { currentAccount = { ...accounts.CLIENT, id: 100, nume: body.nume, email: body.email, greutate: 0, inaltime: 0 }; return reply(config, currentAccount, 201) }
    if (path === '/auth/logout') { currentAccount = null; return reply(config, null, 204) }
    if (path === '/auth/update-profile') { currentAccount = { ...currentAccount, ...body }; return reply(config, currentAccount) }
    if (path === '/abonamente/tipuri') return reply(config, [{ id: 1, denumire: 'Full', pretBani: 10000, moneda: 'RON', durataZile: 30, beneficii: 'Synthetic', entitlements: ['GROUP_CLASS_BOOKING'], esteActiv: true, disponibil: true, necesitaRevizuire: false }])
    if (/^\/abonamente\/client\/\d+\/activ$/.test(path)) return reply(config, null, 204)
    if (/^\/abonamente\/client\/\d+\/istoric$/.test(path)) return reply(config, [])
    if (/^\/abonamente\/client\/\d+\/eligibilitate$/.test(path)) return reply(config, { valid: false, membershipId: null, entitlements: [], reason: 'MEMBERSHIP_REQUIRED', evaluatedAt: '2031-04-05T12:00:00Z', localSimulationEnabled: true })
    if (/^\/trainer\/\d+\/dashboard-stats$/.test(path)) return reply(config, { activeClients: 0, pendingRequests: 0, classesCreated: 0, upcomingClasses: 0, totalPlans: 0 })
    if (path === '/admin/dashboard') return reply(config, { totalUsers: 0, activeMembers: 0, monthlyRevenueBani: 0,
      subscriptionsPurchasedThisMonth: 0, upcomingClasses: 0, totalTrainers: 0, month: '2031-04', timeZone: 'Europe/Chisinau', currency: 'RON', sandbox: true })
    if (/^\/plans\/client\/\d+\/active$/.test(path)) return reply(config, { message: 'No plan' })
    if (/^\/colaborari\/activ\/\d+$/.test(path)) return reply(config, null)
    if (method === 'GET') return reply(config, [])
    return reply(config, { error: 'UNEXPECTED_TEST_REQUEST' }, 400)
  }
  api.defaults.adapter = adapter
  axios.defaults.adapter = adapter
  return {
    requests,
    on(method, path, handler) { handlers.set(method+' '+path, handler) },
    setAccount(account) { currentAccount = account },
    restore() { api.defaults.adapter = oldApi; axios.defaults.adapter = oldAxios; resetSessionTransport() },
  }
}
