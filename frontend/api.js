import axios from 'axios';

const API_URL = '';
const api = axios.create({ baseURL: '/api', withCredentials: true });
let csrfPromise;
let csrfController;
let sessionVersion = 0;
const apiListeners = new Set();

// Transport metadata only. AuthProvider exclusively owns the current account.
export const subscribeToApiEvents = listener => {
    apiListeners.add(listener);
    return () => apiListeners.delete(listener);
};
const publish = event => apiListeners.forEach(listener => listener(event));
export const resetSessionTransport = () => {
    sessionVersion++;
    csrfController?.abort();
    csrfController = undefined;
    csrfPromise = undefined;
};
const clearCsrf = () => {
    csrfController?.abort();
    csrfController = undefined;
    csrfPromise = undefined;
};
const csrf = () => {
    if (!csrfPromise) {
        const revision = sessionVersion;
        csrfController = new AbortController();
        csrfPromise = axios.get('/api/auth/csrf', { withCredentials: true, signal: csrfController.signal })
            .then(response => response.data)
            .catch(error => { if (revision === sessionVersion) csrfPromise = undefined; throw error; });
    }
    return csrfPromise;
};
api.interceptors.request.use(async config => {
    config.sessionVersion ??= sessionVersion;
    if (config.sessionVersion !== sessionVersion) throw new axios.CanceledError('Session changed');
    if (!['get', 'head', 'options'].includes(config.method)) {
        const token = await csrf();
        if (config.sessionVersion !== sessionVersion) throw new axios.CanceledError('Session changed');
        config.headers[token.headerName] = token.token;
    }
    return config;
});
api.interceptors.response.use(response => response, async error => {
    const { response, config } = error;
    if (!config || config.sessionVersion !== sessionVersion || config.signal?.aborted) return Promise.reject(error);
    if (response?.status === 403 && response.data?.error === 'CSRF_INVALID' && !config.csrfRetried) {
        clearCsrf();
        return api({ ...config, csrfRetried: true });
    }
    if (response?.status === 401 && !['/auth/login', '/auth/signup'].includes(config.url)) {
        clearCsrf();
        publish({ type: 'unauthenticated' });
    } else if (response?.status === 403) {
        publish({ type: 'forbidden' });
    }
    return Promise.reject(error);
});
export default api;

export const businessErrorMessage = (error, fallback) => ({
    INVALID_REQUEST: 'Verifică datele introduse.',
    ACCESS_DENIED: 'Nu ai permisiunea necesară pentru această acțiune.',
    NOT_FOUND: 'Elementul selectat nu mai este disponibil.',
    RESOURCE_CONFLICT: 'Acțiunea nu poate fi finalizată deoarece există date asociate.',
    CLASS_FULL: 'Clasa este deja completă.',
    RESERVATION_ALREADY_EXISTS: 'Ești deja înscris la această clasă.',
    MEMBERSHIP_REQUIRED: 'Ai nevoie de un abonament valabil pentru acest serviciu. Consultă pagina Abonament.',
    MEMBERSHIP_EXPIRED: 'Abonamentul a expirat. Reînnoiește accesul din pagina Abonament.',
    MEMBERSHIP_NOT_STARTED: 'Abonamentul nu a început încă. Accesul devine disponibil la începutul perioadei.',
    MEMBERSHIP_ENDED: 'Abonamentul a fost încheiat. Consultă ofertele din pagina Abonament.',
    ENTITLEMENT_REQUIRED: 'Abonamentul curent nu include acest serviciu. Consultă beneficiile ofertelor.',
    MEMBERSHIP_ALREADY_EXISTS: 'Ai deja un abonament curent sau programat. Activarea inițială nu îl poate înlocui.',
    MEMBERSHIP_SAME_OFFER: 'Acesta este deja planul curent. Folosește reînnoirea pentru o perioadă viitoare.',
    MEMBERSHIP_TRANSITION_CONFLICT: 'Perioada a fost deja modificată sau are o reînnoire programată. Reîncarcă datele.',
    MEMBERSHIP_CONFLICT: 'Abonamentul a fost modificat de o altă cerere. Reîncarcă datele înainte de a reîncerca.',
    OFFER_UNAVAILABLE: 'Oferta nu mai este disponibilă pentru activări noi.',
    OFFER_REVIEW_REQUIRED: 'Oferta necesită un preț pozitiv și beneficii structurate valide înainte de reactivare.',
    OFFER_OPERATION_REQUIRED: 'Deschide din nou formularul pentru a trimite oferta cu un identificator valid.',
    OFFER_OPERATION_CONFLICT: 'Această cerere a fost deja folosită cu alte date sau pentru alt cont Stripe.',
    STRIPE_INTERVAL_UNSUPPORTED: 'Pentru o ofertă Stripe, durata trebuie să fie între 1 și 1095 de zile.',
    STRIPE_PROVISIONING_FAILED: 'Oferta nu a fost publicată. Verifică Stripe și reîncearcă cu aceleași date.',
    OFFER_PROVISIONING_SAVE_FAILED: 'Oferta nu a putut fi salvată local. Reîncearcă cu aceleași date pentru a păstra aceeași operațiune Stripe.',
    OFFER_PROVISIONING_REVIEW: 'Cererea Stripe este prea veche pentru o reîncercare automată. Verifică produsele și prețurile din sandbox.',
    OFFER_STRIPE_MANAGED: 'Oferta are o configurare Stripe în curs. Finalizează configurarea înainte de a o modifica.',
    OFFER_STRIPE_ACCOUNT_REQUIRED: 'Modificarea necesită contul Stripe sandbox asociat ofertei.',
    OFFER_CHECKOUT_PENDING: 'Oferta are o sesiune Checkout nerezolvată. Reîncearcă după închiderea sau confirmarea ei.',
    OFFER_UPDATE_PENDING: 'Oferta are o modificare Stripe în curs. Reîncearcă operațiunea inițială cu aceleași date.',
    STRIPE_OFFER_UPDATE_FAILED: 'Modificarea nu a fost confirmată de Stripe. Reîncearcă cu aceleași date.',
    CHECKOUT_UNAVAILABLE: 'Plata prin Stripe este momentan indisponibilă.',
    CHECKOUT_OFFER_UNAVAILABLE: 'Oferta selectată nu este disponibilă pentru plată.',
    CHECKOUT_MEMBERSHIP_EXISTS: 'Ai deja o perioadă de abonament activă sau programată.',
    CHECKOUT_ALREADY_OPEN: 'Ai deja o sesiune Checkout deschisă. O poți închide înainte să alegi altă ofertă.',
    CHECKOUT_PENDING_VERIFICATION: 'O sesiune Checkout a fost finalizată în Stripe și așteaptă verificarea plății.',
    CHECKOUT_BLOCKS_SIMULATION: 'Închide sesiunea Checkout înainte de a simula un abonament.',
    CHECKOUT_RETRY_ORIGINAL: 'Reîncearcă plata pentru oferta inițială pentru a recupera sesiunea Checkout.',
    CHECKOUT_EXPIRED: 'Sesiunea Checkout a expirat. Încearcă din nou.',
    CHECKOUT_STATE_CHANGED: 'Sesiunea Checkout s-a schimbat. Încearcă din nou.',
    CHECKOUT_REVIEW_REQUIRED: 'Sesiunea de plată necesită verificare înainte de a continua.',
    CHECKOUT_PROVIDER_FAILED: 'Stripe nu a putut procesa cererea. Încearcă din nou.',
    STRIPE_CANCELLATION_FAILED: 'Stripe nu a confirmat anularea. Încearcă din nou.',
    STRIPE_CANCELLATION_UNAVAILABLE: 'Anularea abonamentului Stripe nu este disponibilă momentan.',
    STRIPE_SUBSCRIPTION_NOT_FOUND: 'Nu există un abonament Stripe disponibil pentru anulare.',
    LOCAL_SIMULATION_DISABLED: 'Simularea locală este dezactivată. Achiziția cu plată nu este încă disponibilă.',
}[error?.response?.data?.error] || fallback);

export const fetchCurrentAccount = async config => (await api.get('/auth/me', config)).data;
export const updateAccountProfile = async data => (await api.put('/auth/update-profile', data)).data;
export const logout = async () => {
    await api.post('/auth/logout');
    clearCsrf();
};
export const login = async (email, password) => {
    const response = await api.post('/auth/login', { email, password });
    if (response.config.sessionVersion === sessionVersion) clearCsrf();
    return response.data;
};
export const signup = async data => {
    const response = await api.post('/auth/signup', data);
    if (response.config.sessionVersion === sessionVersion) clearCsrf();
    return response.data;
};

export const getTipuriAbonament = async (config) => {
    return await api.get(`${API_URL}/abonamente/tipuri`, config);
};

export const getRezervari = async (userId, config) => {
    return await api.get(`${API_URL}/rezervari/user/${userId}`, config);
};

export const cancelRezervare = async (rezervareId) => {
    return await api.delete(`${API_URL}/rezervari/${rezervareId}`);
};

export const getAntrenori = async (config) => {
    return await api.get(`${API_URL}/utilizatori/antrenori`, config);
};

export const solicitaAntrenor = async (trainerId) => {
    return await api.post(`${API_URL}/colaborari/solicita`, { trainerId });
};

export const getAntrenorActiv = async (clientId, config) => {
    return await api.get(`${API_URL}/colaborari/activ/${clientId}`, config);
};

export const getPendingTrainerIds = async (clientId, config) => {
    return await api.get(`${API_URL}/colaborari/client/${clientId}/pending-trainers`, config);
};

export const getPendingRequests = async (trainerId, config) => {
    return await api.get(`${API_URL}/colaborari/trainer/${trainerId}/pending`, config);
};

export const getActiveClients = async (trainerId, config) => {
    return await api.get(`${API_URL}/colaborari/trainer/${trainerId}/accepted`, config);
};

export const getTrainerDashboardStats = async (trainerId, config) => {
    return await api.get(`${API_URL}/trainer/${trainerId}/dashboard-stats`, config);
};

export const getTrainerUpcomingClasses = async (trainerId, config) => {
    return await api.get(`${API_URL}/trainer/${trainerId}/upcoming-classes`, config);
};

export const createTrainingPlan = async (planData) => {
    return await api.post(`${API_URL}/plans`, planData);
};

export const getTrainerPlans = async (trainerId, config) => {
    return await api.get(`${API_URL}/plans/trainer/${trainerId}`, config);
};

export const getActivePlanForClient = async (clientId, config) => {
    return await api.get(`${API_URL}/plans/client/${clientId}/active`, config);
};

export const acceptRequest = async (colaborareId) => {
    return await api.put(`${API_URL}/colaborari/${colaborareId}/accept`);
};

export const rejectRequest = async (colaborareId) => {
    return await api.put(`${API_URL}/colaborari/${colaborareId}/reject`);
};
