import { useCallback, useEffect, useRef, useState } from 'react'
import { isCancel } from 'axios'

// A loader is memoized by its caller. No cache or account state lives in this hook.
export function useAsyncResource(loader, initialData) {
  const [state, setState] = useState({ data: initialData, loading: true, error: null })
  const mounted = useRef(false)
  const sequence = useRef(0)
  const controller = useRef(null)
  const refreshQueued = useRef(false)
  const load = useCallback(async function loadResource(background) {
    if (!mounted.current) return undefined
    if (background && controller.current) {
      refreshQueued.current = true
      return undefined
    }
    refreshQueued.current = false
    const ticket = ++sequence.current
    controller.current?.abort()
    const request = new AbortController()
    controller.current = request
    if (!background) setState(previous => ({ ...previous, loading: true, error: null }))
    try {
      const data = await loader(request.signal)
      if (mounted.current && ticket === sequence.current) setState({ data, loading: false, error: null })
      return data
    } catch (error) {
      request.abort()
      if (!background && !isCancel(error) && mounted.current && ticket === sequence.current) {
        setState(previous => ({ ...previous, loading: false, error }))
      }
      return undefined
    } finally {
      if (controller.current === request) {
        controller.current = null
        if (refreshQueued.current) loadResource(true)
      }
    }
  }, [loader])
  const reload = useCallback(() => load(false), [load])
  const refresh = useCallback(() => load(true), [load])

  const cancelPending = useCallback(() => {
    mounted.current = false; sequence.current++; controller.current?.abort()
    controller.current = null
    refreshQueued.current = false
  }, [])
  useEffect(() => {
    mounted.current = true
    let active = true
    // Begin external I/O in a microtask; cleanup also covers StrictMode's discarded setup.
    Promise.resolve().then(() => { if (active) reload() })
    return () => { active = false; cancelPending() }
  }, [reload, cancelPending])

  const updateData = useCallback(update => {
    if (mounted.current) setState(previous => ({ ...previous, data: typeof update === 'function' ? update(previous.data) : update }))
  }, [])
  return { ...state, reload, refresh, updateData }
}
