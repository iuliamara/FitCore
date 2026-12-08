import { Bell, Save } from 'lucide-react'
import { OperationsHeader, OperationsSection } from '../components/operations/OperationsUI'

const notifications = [
  'Confirmare rezervare clasă',
  'Anulare rezervare',
  'Solicitare antrenor acceptată',
  'Plan de antrenament actualizat',
]

export default function AdminNotifications() {
  return <div className="ops-page">
    <OperationsHeader icon={Bell} title="Configurare notificări" description="Previzualizare a setărilor pentru notificările adresate clienților." />
    <div className="ops-columns">
      <OperationsSection id="admin-expiry-alerts" title="Alerte de expirare">
        <p className="ops-muted">Setările demonstrative sunt doar pentru vizualizare.</p>
        <fieldset className="ops-form ops-disabled-fields" disabled>
          <div className="form-group">
            <label htmlFor="adminnotifications-field-1">Cu câte zile înainte</label>
            <input id="adminnotifications-field-1" type="number" />
          </div>
          <div className="form-group">
            <label htmlFor="adminnotifications-field-2">Mesaj notificare</label>
            <textarea id="adminnotifications-field-2" rows={3} />
          </div>
          <div className="ops-actions">
            <button type="button" className="btn-primary ops-button"><Save size={16} aria-hidden="true" /> Salvează setările</button>
          </div>
        </fieldset>
      </OperationsSection>
      <OperationsSection id="admin-other-alerts" title="Alte notificări">
        <ul className="ops-list">{notifications.map(notification => <li className="ops-row" key={notification}>
          <span>{notification}</span><span className="badge badge-basic">Demonstrativ</span>
        </li>)}</ul>
      </OperationsSection>
    </div>
  </div>
}
