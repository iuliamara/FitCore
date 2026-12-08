import { useEffect, useRef, useState, useSyncExternalStore } from 'react'
import { Link, matchPath, Outlet, useLocation } from 'react-router'
import { ChevronRight, Menu, PanelLeftClose, PanelLeftOpen } from 'lucide-react'
import { useAnimate } from 'motion/react'
import Sidebar from '../Sidebar'
import Brand from './Brand'
import { InlineAlert } from '../feedback/Feedback'
import { useAuth } from '../../auth/useAuth'
import { dashboardFor, navigation, roleNames } from '../../app/routing/navigation'

const mobileQuery = '(max-width: 760px)'
const motionQuery = '(prefers-reduced-motion: reduce)'
const isMobile = () => window.matchMedia?.(mobileQuery).matches ?? false
const prefersReducedMotion = () => window.matchMedia?.(motionQuery).matches ?? false
const subscribeToViewport = update => subscribeToMedia(mobileQuery, update)
const subscribeToMotion = update => subscribeToMedia(motionQuery, update)

function subscribeToMedia(query, update) {
  const media = window.matchMedia?.(query)
  media?.addEventListener('change', update)
  return () => media?.removeEventListener('change', update)
}

function MobileNavigation({ dialog, role }) {
  const [open, setOpen] = useState(false)
  const closeMenu = () => {
    dialog.current.close()
    setOpen(false)
  }

  return <>
    <Link className="app-brand" to={dashboardFor(role)} aria-label="FitCore"><Brand /></Link>
    <button type="button" className="icon-button mobile-menu-button" aria-label="Deschide navigarea"
      aria-controls="mobile-navigation" aria-expanded={open}
      onClick={() => { dialog.current.showModal(); setOpen(true) }}>
      <Menu size={22} aria-hidden="true" />
    </button>
    <dialog className="mobile-drawer" id="mobile-navigation" aria-label="Meniu FitCore" ref={dialog}
      onClose={() => setOpen(false)} onClick={event => {
        if (event.target === event.currentTarget) closeMenu()
      }}>
      <Sidebar onClose={closeMenu} />
    </dialog>
  </>
}

export default function AppShell() {
  const { account, role, notice, dismissNotice } = useAuth()
  return <Workspace key={account.id} role={role} notice={notice} dismissNotice={dismissNotice} />
}

function Workspace({ role, notice, dismissNotice }) {
  const { pathname } = useLocation()
  const mobile = useSyncExternalStore(subscribeToViewport, isMobile)
  const [collapsed, setCollapsed] = useState(false)
  const dialog = useRef(null)
  const main = useRef(null)
  const previousPath = useRef(pathname)
  const [page, animate] = useAnimate()
  const reducedMotion = useSyncExternalStore(subscribeToMotion, prefersReducedMotion)
  const current = navigation[role]?.find(item => matchPath(item.path, pathname))

  useEffect(() => {
    if (previousPath.current !== pathname) {
      previousPath.current = pathname
      dialog.current?.close()
      main.current?.focus({ preventScroll: true })
      main.current?.scrollIntoView?.({ block: 'start', behavior: 'instant' })
    }

    // Animate the existing outlet so URL updates never remount a page or restart its subscriptions.
    if (!reducedMotion && page.current?.animate) {
      const animation = animate(page.current, { opacity: [0.85, 1], y: [8, 0] }, {
        duration: 0.24, ease: [0.2, 0.7, 0.2, 1],
      })
      return () => animation.cancel()
    }
  }, [animate, page, pathname, reducedMotion])

  const ToggleIcon = collapsed ? PanelLeftOpen : PanelLeftClose

  return <div className="app-layout" data-theme={role} data-collapsed={collapsed && !mobile}>
    <a className="skip-link" href="#main-content">Sari la conținut</a>
    {!mobile && <Sidebar collapsed={collapsed} />}
    <div className="workspace">
      <header className="app-header">
        {mobile ? <MobileNavigation dialog={dialog} role={role} /> : <>
          <button type="button" className="icon-button" aria-controls="app-sidebar" aria-expanded={!collapsed}
            aria-label={collapsed ? 'Extinde bara laterală' : 'Restrânge bara laterală'}
            onClick={() => setCollapsed(value => !value)}>
            <ToggleIcon size={20} aria-hidden="true" />
          </button>
          <div className="app-location" aria-hidden="true">
            <span>{roleNames[role]}</span>
            {current && <><ChevronRight size={14} /><strong>{current.label}</strong></>}
          </div>
        </>}
      </header>
      <main className="main-content" id="main-content" ref={main} tabIndex={-1}>
        <InlineAlert onDismiss={dismissNotice}>{notice}</InlineAlert>
        {current?.demo && <InlineAlert tone="info">Pagină demonstrativă: datele și acțiunile afișate nu sunt conectate la servicii reale.</InlineAlert>}
        <div ref={page}><Outlet /></div>
      </main>
    </div>
  </div>
}
