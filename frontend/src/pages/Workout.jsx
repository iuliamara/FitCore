import { getCurrentUser } from '../../api'
import { useEffect, useState } from 'react';
import { getActivePlanForClient } from '../../api';

function Workout({ onNavigate }) {
  const [plan, setPlan] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const user = getCurrentUser();
    if (user?.id) {
      getActivePlanForClient(user.id)
        .then((response) => {
          if (response.data?.id) {
            setPlan(response.data);
          } else {
            setPlan(null);
          }
        })
        .catch((error) => {
          console.error(error);
          setPlan(null);
        })
        .finally(() => setLoading(false));
    } else {
      // eslint-disable-next-line react-hooks/set-state-in-effect -- Preserve the existing no-session loading fallback without changing initialization timing.
      setLoading(false);
    }
  }, []);

  const genericPlans = [
    'Începător — Full Body',
    'Cardio & Condiție Fizică',
    'Forță — Intermediar',
  ];

  return (
    <div className="app-layout">
      <div className="sidebar">
        <h1 className="logo">FitCore</h1>
        <nav>
          <button className="nav-item" onClick={() => onNavigate('dashboard')}>Tablou de bord</button>
          <button className="nav-item" onClick={() => onNavigate('profile')}>Profilul meu</button>
          <button className="nav-item" onClick={() => onNavigate('subscription')}>Abonament</button>
          <button className="nav-item" onClick={() => onNavigate('schedule')}>Program clase</button>
          <button className="nav-item" onClick={() => onNavigate('bookings')}>Rezervările mele</button>
          <button className="nav-item" onClick={() => onNavigate('trainers')}>Antrenori</button>
          <button className="nav-item active">Plan antrenament</button>
        </nav>
        <button className="nav-logout" onClick={() => onNavigate('login')}>Deconectare</button>
      </div>

      <div className="main-content">
        <div className="page-header">
          <h2>Planul meu de antrenament</h2>
          <p className="subtitle">Creat de antrenorul tău personal.</p>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>{plan ? `Plan activ: ${plan.tipPlan}` : 'Niciun plan activ'}</h3>
            {plan && <span className="badge badge-active">Status: {plan.status}</span>}
          </div>

          {loading ? (
            <div className="empty-state">Se încarcă planul...</div>
          ) : plan ? (
            <table className="table">
              <thead>
                <tr>
                  <th>#</th>
                  <th>Exercițiu</th>
                  <th>Serii</th>
                  <th>Repetări</th>
                </tr>
              </thead>
              <tbody>
                {plan.exercitii.map((ex, i) => (
                  <tr key={i}>
                    <td>
                      <div className="ex-number">{i + 1}</div>
                    </td>
                    <td style={{ fontWeight: '500' }}>{ex.nume}</td>
                    <td>{ex.serii}</td>
                    <td>{ex.repetari}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          ) : (
            <div className="empty-state">
              Nu ai un plan activ momentan. Cere un plan antrenorului tău sau urmărește planurile generice.
            </div>
          )}
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Planuri generale</h3>
          </div>
          {genericPlans.map((planText, i) => (
            <div className="generic-plan-row" key={i}>
              <span>{planText}</span>
              <button className="btn-secondary">Vezi</button>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

export default Workout;
