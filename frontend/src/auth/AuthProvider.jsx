import { useCallback, useEffect, useRef, useState } from 'react'
import { CanceledError, isCancel } from 'axios'
import { fetchCurrentAccount, login as requestLogin, signup as requestSignup,
  logout as requestLogout, updateAccountProfile, resetSessionTransport, subscribeToApiEvents } from '../../api'
import { AuthContext } from './AuthContext'
import { navigation } from '../app/routing/navigation'

const initial = { account: null, status: 'loading', pending: null, initializationError: null, notice: '' }
const validAccount = account => {
  if (!account?.id || !navigation[account.rol]) throw new Error('Unsupported account response')
  return account
}

export default function AuthProvider({ children }) {
  const [state, setState] = useState(initial)
  const currentAccountId = state.account?.id
  const mounted = useRef(false)
  const generation = useRef(0)
  const accountRead = useRef(0)
  const currentRead = useRef(null)
  const queue = useRef(Promise.resolve())
  const enqueue = useCallback(work => {
    const result = queue.current.catch(() => {}).then(work)
    queue.current = result.catch(() => {})
    return result
  }, [])

  const invalidate = useCallback(() => {
    generation.current++; accountRead.current++; currentRead.current?.abort()
    resetSessionTransport()
    if (mounted.current) setState(previous => ({ ...initial, status: 'anonymous',
      notice: previous.account ? 'Sesiunea a expirat. Autentifică-te din nou.' : '' }))
  }, [])

  const restore = useCallback(async (initializing = false) => {
    const ticket = generation.current
    const read = ++accountRead.current
    currentRead.current?.abort()
    const controller = new AbortController()
    currentRead.current = controller
    if (!initializing) setState(previous => ({ ...previous, status: previous.account ? 'authenticated' : 'loading', initializationError: null }))
    try {
      const account = validAccount(await enqueue(() => fetchCurrentAccount({ signal: controller.signal })))
      if (mounted.current && ticket === generation.current && read === accountRead.current) {
        setState({ ...initial, status: 'authenticated', account })
      }
      return account
    } catch (error) {
      if (isCancel(error) || !mounted.current || ticket !== generation.current || read !== accountRead.current) return null
      if (error.response?.status === 401) invalidate()
      else setState(previous => previous.account
        ? { ...previous, notice: 'Contul nu a putut fi reîmprospătat. Verifică conexiunea și reîncearcă.' }
        : { ...initial, status: 'error', initializationError: error })
      return null
    }
  }, [enqueue, invalidate])
  const refreshAccount = useCallback(() => restore(), [restore])
  const cancelPendingReads = useCallback(() => {
    generation.current++; accountRead.current++; currentRead.current?.abort()
  }, [])

  useEffect(() => {
    mounted.current = true
    // Remove old credentials without using browser storage as identity evidence.
    localStorage.removeItem('user'); localStorage.removeItem('userId')
    sessionStorage.removeItem('user'); sessionStorage.removeItem('userId')
    const unsubscribe = subscribeToApiEvents(event => {
      if (event.type === 'unauthenticated') invalidate()
      if (event.type === 'forbidden' && mounted.current) {
        setState(previous => ({ ...previous, notice: 'Nu ai permisiunea necesară pentru această acțiune.' }))
      }
    })
    restore(true)
    return () => {
      mounted.current = false; cancelPendingReads(); unsubscribe()
    }
  }, [invalidate, restore, cancelPendingReads])

  const authenticate = useCallback(async (kind, credentials) => {
    const ticket = ++generation.current
    accountRead.current++; currentRead.current?.abort(); resetSessionTransport()
    setState({ ...initial, status: 'anonymous', pending: kind })
    try {
      const account = validAccount(await enqueue(() => {
        if (ticket !== generation.current) throw new CanceledError('Superseded authentication')
        return kind === 'login' ? requestLogin(credentials.email, credentials.password) : requestSignup(credentials)
      }))
      if (!mounted.current || ticket !== generation.current) throw new CanceledError('Superseded authentication')
      setState({ ...initial, status: 'authenticated', account,
        pending: kind === 'register' ? 'registration-redirect' : null })
      return account
    } catch (error) {
      if (mounted.current && ticket === generation.current) setState({ ...initial, status: 'anonymous' })
      throw error
    }
  }, [enqueue])
  const login = useCallback((email, password) => authenticate('login', { email, password }), [authenticate])
  const register = useCallback(data => authenticate('register', data), [authenticate])
  const finishRegistrationNavigation = useCallback(() => {
    setState(previous => previous.pending === 'registration-redirect' ? { ...previous, pending: null } : previous)
  }, [])

  const logout = useCallback(async () => {
    const ticket = ++generation.current
    accountRead.current++; currentRead.current?.abort(); resetSessionTransport()
    setState(previous => ({ ...previous, pending: 'logout', notice: '' }))
    try {
      // Always honor a queued logout, even if another login was requested meanwhile.
      await enqueue(requestLogout)
      if (mounted.current && ticket === generation.current) setState({ ...initial, status: 'anonymous' })
    } catch (error) {
      if (mounted.current && ticket === generation.current) {
        setState(previous => ({ ...previous, pending: null, notice: 'Deconectarea nu a reușit. Verifică conexiunea și reîncearcă.' }))
      }
      throw error
    }
  }, [enqueue])

  const updateProfile = useCallback(async data => {
    const ticket = generation.current
    const read = ++accountRead.current
    const id = currentAccountId
    if (!id) throw new CanceledError('No current account')
    const account = validAccount(await enqueue(() => {
      if (ticket !== generation.current) throw new CanceledError('Session changed')
      return updateAccountProfile(data)
    }))
    if (!mounted.current || ticket !== generation.current) throw new CanceledError('Session changed')
    if (read === accountRead.current) {
      setState(previous => previous.account?.id === id ? { ...previous, account } : previous)
    }
    return account
  }, [enqueue, currentAccountId])
  const dismissNotice = useCallback(() => setState(previous => ({ ...previous, notice: '' })), [])

  return <AuthContext.Provider value={{ ...state, role: state.account?.rol, authenticated: state.status === 'authenticated',
    login, register, logout, refreshAccount, updateProfile, dismissNotice, finishRegistrationNavigation }}>{children}</AuthContext.Provider>
}
