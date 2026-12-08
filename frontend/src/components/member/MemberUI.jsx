import { CalendarDays, Clock3, UsersRound } from 'lucide-react'

const classDate = new Intl.DateTimeFormat('ro-RO', { weekday: 'long', day: 'numeric', month: 'long' })
const classTime = new Intl.DateTimeFormat('ro-RO', { hour: '2-digit', minute: '2-digit' })

export function MemberHeader({ icon, title, description, children, className = '' }) {
  return <header className={`member-hero ${className}`}>
    <div className="member-hero-copy">
      <IconTile icon={icon} />
      <h2>{title}</h2>
      {description && <p>{description}</p>}
      {children}
    </div>
  </header>
}

export function IconTile({ icon }) {
  const Icon = icon
  return <span className="member-icon"><Icon size={20} aria-hidden="true" /></span>
}

export function ClassCard({ group, showDate = true, showAvailability = true, children, status }) {
  const date = new Date(group.dataOra)
  return <article className="member-panel member-class-card" aria-label={group.tip || 'Clasă'}>
    <div className="member-class-heading">
      <time dateTime={group.dataOra}><Clock3 size={16} aria-hidden="true" />{classTime.format(date)}</time>
      {status}
    </div>
    <h4>{group.tip || 'Clasă'}</h4>
    {showDate && <p className="member-meta"><CalendarDays size={16} aria-hidden="true" />{classDate.format(date)}</p>}
    {showAvailability && Number.isFinite(group.locuriDisponibile) && Number.isFinite(group.capacitateMaxima)
      && <p className="member-meta"><UsersRound size={16} aria-hidden="true" />Locuri disponibile <strong>{group.locuriDisponibile}/{group.capacitateMaxima}</strong></p>}
    {children && <div className="member-card-actions">{children}</div>}
  </article>
}

export function BookingCards({ bookings, onCancel, pendingId }) {
  return <div className="member-card-grid">{bookings.map(({ id, clasa }) =>
    <ClassCard key={id} group={clasa} showAvailability={Boolean(onCancel)}
      status={onCancel ? <span className="badge badge-active">Confirmat</span> : <span className="badge badge-basic">Trecut</span>}>
      {onCancel && <button type="button" className="btn-danger-sm member-action" disabled={pendingId != null}
        onClick={() => onCancel(id)}>{pendingId === id ? 'Se anulează…' : 'Anulează'}</button>}
    </ClassCard>)}</div>
}
