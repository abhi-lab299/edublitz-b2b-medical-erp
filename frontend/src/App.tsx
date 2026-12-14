import { Routes, Route, Navigate, useLocation } from 'react-router-dom'
import { useAuthStore } from './store/authStore'
import LoginPage from './pages/auth/LoginPage'
import RegisterPage from './pages/auth/RegisterPage'
import ForgotPasswordPage from './pages/auth/ForgotPasswordPage'
import ForcePasswordChangePage from './pages/auth/ForcePasswordChangePage'
import ProfileSettingsPage from './pages/ProfileSettingsPage'
import AdminDashboard from './pages/auth/admin/AdminDashboard'
import DistributorDashboard from './pages/distributor/DistributorDashboard'
import HospitalDashboard from './pages/hospital/HospitalDashboard'
import DriverDashboard from './pages/driver/DriverDashboard'
import DriverManagementPage from './pages/distributor/DriverManagementPage'
import ProductsPage from './pages/ProductsPage'
import InventoryPage from './pages/hospital/InventoryPage'
import InventoryReturnsPage from './pages/InventoryReturnsPage'
import OrdersPage from './pages/OrdersPage'
import AnalyticsPage from './pages/AnalyticsPage'
import OrderDetailPage from './pages/OrderDetailPage'
import DashboardLayout from './pages/layout/DashboardLayout'
import NotFoundPage from './pages/NotFoundPage'

function PrivateRoute({ children }: { children: React.ReactNode }) {
  const isAuthenticated = useAuthStore((s) => s.isAuthenticated)
  const user = useAuthStore((s) => s.user)
  const location = useLocation()
  if (!isAuthenticated) return <Navigate to="/login" replace />
  if (user?.mustChangePassword && location.pathname !== '/force-password-change') {
    return <Navigate to="/force-password-change" replace />
  }
  if (!user?.mustChangePassword && location.pathname === '/force-password-change') {
    return <Navigate to="/dashboard" replace />
  }
  return <>{children}</>
}

function RoleRoute({ role, children }: { role: string | string[]; children: React.ReactNode }) {
  const user = useAuthStore((s) => s.user)
  if (!user) return <Navigate to="/login" replace />
  const allowedRoles = Array.isArray(role) ? role : [role]
  if (!allowedRoles.includes(user.role)) return <Navigate to="/dashboard" replace />
  return <>{children}</>
}

function DashboardRedirect() {
  const user = useAuthStore((s) => s.user)
  if (!user) return <Navigate to="/login" replace />
  if (user.role === 'ADMIN') return <Navigate to="/admin" replace />
  if (user.role === 'DISTRIBUTOR') return <Navigate to="/distributor" replace />
  if (user.role === 'DRIVER') return <Navigate to="/driver" replace />
  return <Navigate to="/hospital" replace />
}

export default function App() {
  return (
    <Routes>
      {/* Public routes */}
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />
      <Route path="/forgot-password" element={<ForgotPasswordPage />} />
      <Route path="/force-password-change" element={<PrivateRoute><ForcePasswordChangePage /></PrivateRoute>} />

      {/* Protected routes */}
      <Route
        path="/"
        element={
          <PrivateRoute>
            <DashboardLayout />
          </PrivateRoute>
        }
      >
        <Route index element={<Navigate to="/dashboard" replace />} />
        <Route path="dashboard" element={<DashboardRedirect />} />

        <Route path="admin" element={
          <RoleRoute role="ADMIN"><AdminDashboard /></RoleRoute>
        } />

        <Route path="distributor" element={
          <RoleRoute role="DISTRIBUTOR"><DistributorDashboard /></RoleRoute>
        } />

        <Route path="hospital" element={
          <RoleRoute role="HOSPITAL"><HospitalDashboard /></RoleRoute>
        } />

        <Route path="driver" element={
          <RoleRoute role="DRIVER"><DriverDashboard /></RoleRoute>
        } />

        <Route path="drivers" element={
          <RoleRoute role={['ADMIN', 'DISTRIBUTOR']}><DriverManagementPage /></RoleRoute>
        } />

        <Route path="products" element={<ProductsPage />} />
        <Route path="inventory" element={<InventoryPage />} />
        <Route path="returns" element={<InventoryReturnsPage />} />
        <Route path="orders" element={<OrdersPage />} />
        <Route path="analytics" element={<AnalyticsPage />} />
        <Route path="settings" element={<ProfileSettingsPage />} />
        <Route path="orders/:id" element={<OrderDetailPage />} />
      </Route>

      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  )
}
