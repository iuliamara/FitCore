import { ChartNoAxesColumnIncreasing, FileText } from 'lucide-react'
import { OperationsHeader, OperationsSection } from '../components/operations/OperationsUI'

export default function AdminReports() {
  return <div className="ops-page">
    <OperationsHeader icon={ChartNoAxesColumnIncreasing} title="Rapoarte financiare" description="Previzualizare a interfeței de raportare pentru vânzări." />
    <div className="ops-columns">
      <OperationsSection id="admin-report-period" title="Perioada raportului">
        <fieldset className="ops-form ops-disabled-fields" disabled>
          <div className="form-grid">
            <div className="form-group">
              <label htmlFor="adminreports-field-1">Data de început</label>
              <input id="adminreports-field-1" type="date" />
            </div>
            <div className="form-group">
              <label htmlFor="adminreports-field-2">Data de sfârșit</label>
              <input id="adminreports-field-2" type="date" />
            </div>
          </div>
          <div className="ops-actions">
            <button type="button" className="btn-primary ops-button"><FileText size={16} aria-hidden="true" /> Generează raport</button>
          </div>
        </fieldset>
      </OperationsSection>
      <OperationsSection id="admin-report-summary" title="Rezumat financiar">
        <p className="ops-muted">Pagina demonstrativă nu poate genera rapoarte sau afișa venituri reale.</p>
      </OperationsSection>
    </div>
  </div>
}
