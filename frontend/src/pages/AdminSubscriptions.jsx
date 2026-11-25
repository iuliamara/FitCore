import { useState, useEffect } from 'react'
import axios from 'axios'
import Sidebar from '../components/Sidebar'

function AdminSubscriptions({ onNavigate }) {
  const [subscriptions, setSubscriptions] = useState([])
  const [, setLoading] = useState(true)
  const [showForm, setShowForm] = useState(false)
  const [editingId, setEditingId] = useState(null)
  
  // Mapăm starea la variabilele din entitatea Java
  const [formData, setFormData] = useState({
    denumire: '',
    pret: '',
    durataZile: 30,
    beneficii: ''
  })

  const API_BASE = 'http://localhost:8081/api/abonamente'

  useEffect(() => {
    fetchSubscriptions()
  }, [])

  const fetchSubscriptions = async () => {
    try {
      setLoading(true)
      const response = await axios.get(`${API_BASE}/tipuri`)
      setSubscriptions(response.data)
    } catch (error) {
      console.error('Eroare la încărcare:', error)
    } finally {
      setLoading(false)
    }
  }

  const handleSubmit = async (e) => {
    e.preventDefault();
    try {
      // Asigură tipuri corecte înainte de trimitere
      const dataToSend = {
        denumire: formData.denumire,
        pret: parseFloat(formData.pret),  // Convertește la Double
        durataZile: parseInt(formData.durataZile),  // Convertează la Integer
        beneficii: formData.beneficii,
        ...(editingId ? {} : { esteActiv: true })
      };

      if (editingId) {
        // Corespunde cu @PutMapping("/{id}")
        await axios.put(`${API_BASE}/${editingId}`, dataToSend);
      } else {
        // Corespunde cu @PostMapping (fără sufix)
        await axios.post(API_BASE, dataToSend);
      }
      
      setEditingId(null);
      setShowForm(false);
      setFormData({ denumire: '', pret: '', durataZile: 30, beneficii: '' });
      fetchSubscriptions(); // Reîmprospătează lista
    } catch (error) {
      const errorMsg = typeof error.response?.data === 'string' 
        ? error.response?.data 
        : error.response?.data?.message || JSON.stringify(error.response?.data) || error.message;
      console.error("Detalii eroare:", errorMsg);
      alert("Eroare: " + errorMsg);
    }
};

  const startEdit = (sub) => {
    setEditingId(sub.id)
    setFormData({
      denumire: sub.denumire,
      pret: sub.pret,
      durataZile: sub.durataZile,
      beneficii: sub.beneficii || ''
    })
    setShowForm(true)
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  const handleActivate = async (id) => {
    try {
      await axios.put(`${API_BASE}/${id}/activeaza`)
      fetchSubscriptions()
    } catch (error) {
      alert('Eroare la activare: ' + error.message)
    }
  }

  const handleArchive = async (id) => {
    try {
      await axios.put(`${API_BASE}/${id}/arhiveaza`)
      fetchSubscriptions()
    } catch (error) {
      alert('Eroare la arhivare: ' + error.message)
    }
  }

  return (
    <div className="app-layout">
      {/* Sidebar-ul adaptat */}
      <div className="sidebar">
        <h1 className="logo">FitCore</h1>
        <nav>
          <button className="nav-item" onClick={() => onNavigate('admin-dashboard')}>Tablou de bord</button>
          <button className="nav-item" onClick={() => onNavigate('admin-users')}>Utilizatori</button>
          <button className="nav-item active">Abonamente</button>
          <button className="nav-item" onClick={() => onNavigate('admin-notifications')}>Notificări</button>
          <button className="nav-item" onClick={() => onNavigate('admin-reports')}>Rapoarte</button>
        </nav>
        <button className="nav-logout" onClick={() => onNavigate('login')}>Deconectare</button>
      </div>

      <div className="main-content">
        <div className="page-header">
          <h2>Gestionare abonamente</h2>
          <button className="btn-primary" onClick={() => {
            setShowForm(!showForm)
            setEditingId(null)
            setFormData({ denumire: '', pret: '', durataZile: 30, beneficii: '' })
          }}>
            {showForm ? 'Anulează' : '+ Adaugă tip nou'}
          </button>
        </div>

        {showForm && (
          <div className="card" style={{ marginBottom: '20px', border: editingId ? '1px solid #3b82f6' : 'none' }}>
            <h3>{editingId ? 'Editează Abonament' : 'Abonament Nou'}</h3>
            <form onSubmit={handleSubmit} className="form-grid" style={{ marginTop: '15px' }}>
              <div className="form-group">
                <label>Denumire</label>
                <input 
                  type="text" 
                  required 
                  value={formData.denumire} 
                  onChange={e => setFormData({...formData, denumire: e.target.value})} 
                />
              </div>
              <div className="form-group">
                <label>Preț (RON)</label>
                <input 
                  type="number" 
                  required 
                  value={formData.pret} 
                  onChange={e => setFormData({...formData, pret: e.target.value})} 
                />
              </div>
              <div className="form-group">
                <label>Durată (zile)</label>
                <input 
                  type="number" 
                  required 
                  value={formData.durataZile} 
                  onChange={e => setFormData({...formData, durataZile: e.target.value})} 
                />
              </div>
              <div className="form-group">
                <label>Beneficii</label>
                <input 
                  type="text" 
                  value={formData.beneficii} 
                  onChange={e => setFormData({...formData, beneficii: e.target.value})} 
                />
              </div>
              <button type="submit" className="btn-primary" style={{ gridColumn: 'span 2' }}>
                {editingId ? 'Salvează Modificările' : 'Creează Abonament'}
              </button>
            </form>
          </div>
        )}

        <div className="card">
          <table className="table">
            <thead>
              <tr>
                <th>Denumire</th>
                <th>Preț</th>
                <th>Durată</th>
                <th>Beneficii</th>
                <th>Status</th>
                <th>Acțiuni</th>
              </tr>
            </thead>
            <tbody>
              {subscriptions.map((sub) => (
                <tr key={sub.id}>
                  <td><strong>{sub.denumire}</strong></td>
                  <td>{sub.pret} RON</td>
                  <td>{sub.durataZile} zile</td>
                  <td style={{ fontSize: '12px', color: '#666' }}>{sub.beneficii}</td>
                  <td>
                    <span className={`badge ${sub.esteActiv ? 'badge-active' : 'badge-archived'}`}>
                      {sub.esteActiv ? 'Activ' : 'Arhivat'}
                    </span>
                  </td>
                  <td>
                    <button className="btn-secondary" onClick={() => startEdit(sub)} style={{ marginRight: '5px' }}>
                      Editează
                    </button>
                    {sub.esteActiv ? (
                      <button className="btn-danger-sm" onClick={() => handleArchive(sub.id)}>
                        Arhivează
                      </button>
                    ) : (
                      <button className="btn-success" onClick={() => handleActivate(sub.id)}>
                        Activează
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}

export default AdminSubscriptions
