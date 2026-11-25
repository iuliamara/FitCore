import { useState } from 'react';
import axios from 'axios';

function Login({ onNavigate }) {
  const [role, setRole] = useState('CLIENT'); 
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  const handleLogin = async (e) => {
    e.preventDefault(); // Prevenim reîncărcarea paginii la submit
    setError('');
    setLoading(true);

    try {
      // Apelăm endpoint-ul de Java configurat pe portul 8081
      const response = await axios.post('http://localhost:8081/api/auth/login', {
        email: email,
        parola: password, // Trebuie să corespundă cu denumirea din entitatea User din Java
        rol: role
      });

      const user = response.data;
      setLoading(false);

      // Persistăm datele utilizatorului pentru sesiune[cite: 8]
      localStorage.setItem('user', JSON.stringify(user));

      // Redirecționare în funcție de rolul returnat de backend[cite: 8]
      if (user.rol === 'CLIENT') onNavigate('dashboard');
      else if (user.rol === 'ANTRENOR') onNavigate('trainer-dashboard');
      else if (user.rol === 'ADMIN') onNavigate('admin-dashboard');

    } catch (err) {
      setLoading(false);
      // Preluăm mesajul de eroare returnat de Spring Boot (ex: "Parolă incorectă")[cite: 8]
      setError(err.response?.data || 'Eroare la autentificare. Verifică datele.');
    }
  };

  return (
    <div className="auth-container">
      <div className="auth-box">
        <h1 className="logo">FitCore</h1>
        <h2>Autentificare</h2>
        <p className="subtitle">Alege rolul și introdu datele tale</p>

        {/* Selector de roluri sincronizat cu majusculele din baza de date[cite: 8] */}
        <div className="role-selector">
          <div 
            className={`role-option ${role === 'CLIENT' ? 'role-active' : ''}`} 
            onClick={() => setRole('CLIENT')}
          >
            <div className="role-circle">👤</div>
            <div className="role-label">Client</div>
          </div>
          <div 
            className={`role-option ${role === 'ANTRENOR' ? 'role-active' : ''}`} 
            onClick={() => setRole('ANTRENOR')}
          >
            <div className="role-circle">💪</div>
            <div className="role-label">Antrenor</div>
          </div>
          <div 
            className={`role-option ${role === 'ADMIN' ? 'role-active' : ''}`} 
            onClick={() => setRole('ADMIN')}
          >
            <div className="role-circle">⚙️</div>
            <div className="role-label">Admin</div>
          </div>
        </div>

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