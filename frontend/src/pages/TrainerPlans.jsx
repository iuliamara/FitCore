import { getCurrentUser } from '../../api'
import { useEffect, useState } from 'react';
import { createTrainingPlan, getActiveClients, getTrainerPlans } from '../../api';

function TrainerPlans({ onNavigate }) {
  const [clients, setClients] = useState([]);
  const [plans, setPlans] = useState([]);
  const [selectedClientId, setSelectedClientId] = useState('');
  const [tipPlan, setTipPlan] = useState('Forță');
  const [exercitii, setExercitii] = useState([{ nume: '', serii: '', repetari: '' }]);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [trainerId, setTrainerId] = useState(null);

  const loadClients = async (id) => {
    try {
      const response = await getActiveClients(id);
      setClients(response.data || []);
      if (response.data?.length) {
        setSelectedClientId(response.data[0].clientId);
      }
    } catch (err) {
      console.error(err);
    }
  };

  const loadPlans = async (id) => {
    try {
      const response = await getTrainerPlans(id);
      setPlans(response.data || []);
    } catch (err) {
      console.error(err);
    }
  };

  useEffect(() => {
    const user = getCurrentUser();
    if (user?.id) {
      // eslint-disable-next-line react-hooks/set-state-in-effect -- Preserve mount-time identity hydration from the server-verified session cache and the existing initial render.
      setTrainerId(user.id);
      loadClients(user.id);
      loadPlans(user.id);
    }
  }, []);

  const handleExerciseChange = (index, field, value) => {
    const updated = exercitii.map((item, idx) => idx === index ? { ...item, [field]: value } : item);
    setExercitii(updated);
  };

  const addExercise = () => {
    setExercitii([...exercitii, { nume: '', serii: '', repetari: '' }]);
  };

  const removeExercise = (index) => {
    setExercitii(exercitii.filter((_, idx) => idx !== index));
  };

  const handleSubmit = async () => {
    setMessage('');
    setError('');

    const validExercises = exercitii.filter(ex => ex.nume.trim() && ex.serii && ex.repetari);
    if (!selectedClientId) {
      setError('Selectează un client activ.');
      return;
    }
    if (!validExercises.length) {
      setError('Adaugă cel puțin un exercițiu valid.');
      return;
    }

    try {
      await createTrainingPlan({
        clientId: Number(selectedClientId),
        trainerId: Number(trainerId),
        tipPlan,
        exercitii: validExercises.map((ex) => ({
          nume: ex.nume,
          serii: Number(ex.serii),
          repetari: Number(ex.repetari),
        })),
      });
      setMessage('Planul a fost creat cu succes.');
      setExercitii([{ nume: '', serii: '', repetari: '' }]);
      loadPlans(trainerId);
    } catch (err) {
      setError(err?.response?.data?.error || 'A apărut o eroare la salvare.');
    }
  };

  return (
    <div className="app-layout">
      <div className="sidebar">
        <h1 className="logo">FitCore</h1>
        <nav>
          <button className="nav-item" onClick={() => onNavigate('trainer-dashboard')}>Tablou de bord</button>
          <button className="nav-item" onClick={() => onNavigate('trainer-clients')}>Clienții mei</button>
          <button className="nav-item active">Planuri antrenament</button>
          <button className="nav-item" onClick={() => onNavigate('trainer-classes')}>Gestionare clase</button>
        </nav>
        <button className="nav-logout" onClick={() => onNavigate('login')}>Deconectare</button>
      </div>

      <div className="main-content">
        <div className="page-header">
          <h2>Planuri de antrenament</h2>
          <p className="subtitle">Creează și gestionează planuri personalizate pentru clienți.</p>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Creează plan nou</h3>
          </div>

          <div className="form-grid">
            <div className="form-group">
              <label>Client</label>
              <select value={selectedClientId || ''} onChange={(e) => setSelectedClientId(e.target.value)}>
                <option value="">Selectează client</option>
                {clients.map((client) => (
                  <option key={client.clientId} value={client.clientId}>{client.clientName}</option>
                ))}
              </select>
            </div>
            <div className="form-group">
              <label>Tip plan</label>
              <select value={tipPlan} onChange={(e) => setTipPlan(e.target.value)}>
                <option>Forță</option>
                <option>Cardio</option>
                <option>Tonifiere</option>
                <option>Personalizat</option>
              </select>
            </div>
          </div>

          <div className="exercises-box">
            <div style={{ fontSize: '13px', fontWeight: '500', marginBottom: '10px' }}>
              Exerciții planificate
            </div>
            {exercitii.map((item, index) => (
              <div className="exercise-row" key={index}>
                <div className="ex-number">{index + 1}</div>
                <input
                  className="exercise-input"
                  type="text"
                  placeholder="Nume exercițiu"
                  value={item.nume}
                  onChange={(e) => handleExerciseChange(index, 'nume', e.target.value)}
                />
                <input
                  className="exercise-input"
                  type="number"
                  placeholder="Serii"
                  value={item.serii}
                  onChange={(e) => handleExerciseChange(index, 'serii', e.target.value)}
                />
                <input
                  className="exercise-input"
                  type="number"
                  placeholder="Repetări"
                  value={item.repetari}
                  onChange={(e) => handleExerciseChange(index, 'repetari', e.target.value)}
                />
                <button className="btn-danger-sm" onClick={() => removeExercise(index)}>✕</button>
              </div>
            ))}
            <button className="btn-secondary" style={{ width: '100%', marginTop: '10px' }} onClick={addExercise}>
              + Adaugă exercițiu
            </button>
          </div>

          {error && <div className="error-message">{error}</div>}
          {message && <div className="success-message">{message}</div>}

          <button className="btn-primary" style={{ marginTop: '4px' }} onClick={handleSubmit}>
            Finalizează plan
          </button>
        </div>

        <div className="card">
          <div className="card-header">
            <h3>Planuri create</h3>
          </div>
          <table className="table">
            <thead>
              <tr>
                <th>Client</th>
                <th>Tip plan</th>
                <th>Exerciții</th>
                <th>Status</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {plans.map((plan) => (
                <tr key={plan.id}>
                  <td style={{ fontWeight: '500' }}>{plan.clientName}</td>
                  <td>{plan.tipPlan}</td>
                  <td>{plan.exercitiiCount} exerciții</td>
                  <td><span className="badge badge-active">{plan.status}</span></td>
                  <td><button className="btn-secondary">Vezi</button></td>
                </tr>
              ))}
              {!plans.length && (
                <tr>
                  <td colSpan="5" style={{ textAlign: 'center', color: '#666' }}>Nu există planuri create încă.</td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}

export default TrainerPlans;
