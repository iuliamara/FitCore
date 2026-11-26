import { useState } from 'react';
import { login } from '../../api';

function Login({ onNavigate }) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  const handleLogin = async (e) => {
    e.preventDefault(); // Prevenim reîncărcarea paginii la submit
    setError('');
    setLoading(true);

    try {
      const response = await login(email, password);
      const user = response.data;
      setLoading(false);

      // Redirecționare în funcție de rolul returnat de backend[cite: 8]
      if (user.rol === 'CLIENT') onNavigate('dashboard');
      else if (user.rol === 'ANTRENOR') onNavigate('trainer-dashboard');
      else if (user.rol === 'ADMIN') onNavigate('admin-dashboard');

    } catch (err) {
      setLoading(false);
      setError(err.response?.status === 401 ? 'Email sau parolă incorectă.' : 'Autentificarea nu a reușit. Verifică datele și conexiunea.');
    }
  };

  return (
    <div className="auth-container">
      <div className="auth-box">
        <h1 className="logo">FitCore</h1>
        <h2>Autentificare</h2>
        <p className="subtitle">Introdu datele contului tău</p>

        {error && <div className="error-message" style={{ color: 'red', marginBottom: '10px' }}>{error}</div>}

        <form onSubmit={handleLogin}>
          <div className="form-group">
            <label>Email</label>
            <input 
              type="email" 
              placeholder="nume@exemplu.com" 
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
          </div>

          <div className="form-group">
            <label>Parolă</label>
            <input 
              type="password" 
              placeholder="••••••••" 
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
          </div>

          <button 
            type="submit" 
            className="btn-primary" 
            disabled={loading}
            style={{ width: '100%', marginTop: '10px' }}
          >
            {loading ? 'Se încarcă...' : 'Conectare'}
          </button>
        </form>

        <p className="auth-switch">
          Nu ai cont? <button onClick={() => onNavigate('signup')} className="btn-link">Înregistrează-te</button>
        </p>
      </div>
    </div>
  );
}

export default Login;
