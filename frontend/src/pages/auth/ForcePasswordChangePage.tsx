import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import toast from 'react-hot-toast'
import { LockKeyhole } from 'lucide-react'
import { authApi } from '../../api/auth'
import { useAuthStore } from '../../store/authStore'

export default function ForcePasswordChangePage() {
  const navigate = useNavigate()
  const logout = useAuthStore(s => s.logout)
  const user = useAuthStore(s => s.user)
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [loading, setLoading] = useState(false)

  const submit = async (event: React.FormEvent) => {
    event.preventDefault()
    if (newPassword.length < 8) {
      toast.error('New password must contain at least 8 characters')
      return
    }
    if (newPassword !== confirmPassword) {
      toast.error('New passwords do not match')
      return
    }
    if (currentPassword === newPassword) {
      toast.error('Choose a password different from the temporary password')
      return
    }
    setLoading(true)
    try {
      await authApi.changePassword(currentPassword, newPassword)
      logout()
      toast.success('Password updated. Sign in again with your new password.')
      navigate('/login', { replace: true })
    } catch (err: unknown) {
      toast.error((err as { response?: { data?: { detail?: string } } })?.response?.data?.detail ?? 'Password update failed')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="min-h-screen bg-gradient-to-br from-slate-900 to-blue-900 flex items-center justify-center p-4">
      <div className="w-full max-w-md bg-white rounded-2xl shadow-xl p-8">
        <div className="text-center mb-6">
          <div className="inline-flex items-center justify-center w-14 h-14 bg-blue-100 rounded-2xl mb-3"><LockKeyhole className="w-7 h-7 text-blue-700" /></div>
          <h1 className="text-2xl font-bold text-gray-900">Set your new password</h1>
          <p className="text-sm text-gray-500 mt-2">Your organization created this driver account with a temporary password. Change it before accessing MedFarma.</p>
          <p className="text-xs text-gray-400 mt-2">{user?.email}</p>
        </div>
        <form onSubmit={submit} className="space-y-4">
          <div><label className="form-label">Temporary password</label><input className="form-input" type="password" autoComplete="current-password" required value={currentPassword} onChange={e => setCurrentPassword(e.target.value)} /></div>
          <div><label className="form-label">New password (minimum 8 characters)</label><input className="form-input" type="password" autoComplete="new-password" minLength={8} required value={newPassword} onChange={e => setNewPassword(e.target.value)} /></div>
          <div><label className="form-label">Confirm new password</label><input className="form-input" type="password" autoComplete="new-password" minLength={8} required value={confirmPassword} onChange={e => setConfirmPassword(e.target.value)} /></div>
          <button type="submit" disabled={loading} className="btn-primary w-full py-3">{loading ? 'Updating password…' : 'Change password and continue'}</button>
        </form>
      </div>
    </div>
  )
}
