import { ArrowUpRight } from 'lucide-react'
import { domAnimation, LazyMotion, MotionConfig, m as Motion } from 'motion/react'
import { Link } from 'react-router'
import { EmptyState } from '../feedback/Feedback'

export function OperationsHeader({ icon, title, description, children }) {
  const Icon = icon
  return <header className="ops-header">
    <div className="ops-heading">
      <span className="ops-icon"><Icon size={23} aria-hidden="true" /></span>
      <div><h2>{title}</h2><p>{description}</p></div>
    </div>
    {children && <div className="ops-actions">{children}</div>}
  </header>
}

export function OperationsMetrics({ items, label }) {
  return <LazyMotion features={domAnimation} strict>
    <MotionConfig reducedMotion="user">
      <dl className="ops-metrics" aria-label={label}>{items.map(({ label: metric, value, icon }) => {
        const Icon = icon
        return <Motion.div key={metric} className="ops-metric" whileHover={{ y: -3 }} transition={{ duration: .18 }}>
          <span className="ops-icon"><Icon size={18} aria-hidden="true" /></span>
          <dt>{metric}</dt><dd>{value ?? '—'}</dd>
        </Motion.div>
      })}</dl>
    </MotionConfig>
  </LazyMotion>
}

export function OperationsSection({ id, title, action, children }) {
  return <section className="ops-panel" aria-labelledby={id}>
    <div className="ops-section-heading"><h3 id={id}>{title}</h3>{action}</div>
    {children}
  </section>
}

export function OperationsLink({ to, children }) {
  return <Link className="btn-secondary ops-button" to={to}>
    {children}<ArrowUpRight size={16} aria-hidden="true" />
  </Link>
}

export function OperationsTable({ label, columns, children }) {
  return <div className="ops-table-scroll" role="region" aria-label={label} tabIndex={0}>
    <table className="table">
      <thead><tr>{columns.map(column => <th key={column} scope="col">{column}</th>)}</tr></thead>
      <tbody>{children}</tbody>
    </table>
  </div>
}

export function ClientIdentity({ name, goal }) {
  const initials = name?.trim().split(/\s+/).slice(0, 2).map(part => part[0]).join('').toLocaleUpperCase('ro')
  return <div className="ops-person">
    <span className="ops-avatar" aria-hidden="true">{initials || '—'}</span>
    <div><strong>{name}</strong>{goal !== undefined && <p>Obiectiv: {goal || 'Nespecificat'}</p>}</div>
  </div>
}

export function ClientRequests({ requests, onAccept, onReject, pendingId }) {
  return requests.length ? <ul className="ops-list">{requests.map(client => <li className="ops-row" key={client.id}>
    <ClientIdentity name={client.clientName} goal={client.clientGoal ?? null} />
    <div className="ops-actions" aria-busy={pendingId === client.id}>
      <button type="button" className="btn-primary ops-button" disabled={pendingId != null} onClick={() => onAccept(client.id)}>Acceptă</button>
      <button type="button" className="btn-danger-sm ops-button" disabled={pendingId != null} onClick={() => onReject(client.id)}>Refuză</button>
    </div>
  </li>)}</ul> : <EmptyState>Nu există solicitări noi.</EmptyState>
}
