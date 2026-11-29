import AuthProvider from './auth/AuthProvider'
import AppRoutes from './app/routing/AppRoutes'

export default function App() {
  return <AuthProvider><AppRoutes /></AuthProvider>
}
