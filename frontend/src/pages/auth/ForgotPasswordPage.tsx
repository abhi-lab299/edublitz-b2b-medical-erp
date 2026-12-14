import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import toast from 'react-hot-toast'
import { Activity } from 'lucide-react'
import { authApi } from '../../api/auth'

export default function ForgotPasswordPage() {
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [otp, setOtp] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [sent, setSent] = useState(false)
  const [loading, setLoading] = useState(false)

  const requestCode = async () => {
    if (!email.trim()) { toast.error('Enter your email address'); return }
    setLoading(true)
    try {
      await authApi.forgotPassword(email.trim())
      setSent(true)
      toast.success('If the account exists, a reset code has been sent')
    } catch { toast.error('Could not request password reset') }
    finally { setLoading(false) }
  }

  const reset = async () => {
    if (!/^\d{6}$/.test(otp) || newPassword.length < 8) {
      toast.error('Enter a valid 6-digit OTP and password of at least 8 characters'); return
    }
    setLoading(true)
    try {
      await authApi.resetPassword(email.trim(), otp, newPassword)
      toast.success('Password reset. Sign in with your new password.')
      navigate('/login')
    } catch (err: unknown) {
      toast.error((err as { response?: { data?: { detail?: string } } })?.response?.data?.detail ?? 'Password reset failed')
    } finally { setLoading(false) }
  }

  return <div className="min-h-screen bg-gradient-to-br from-slate-900 to-blue-900 flex items-center justify-center p-4">
    <div className="w-full max-w-md bg-white rounded-2xl shadow-xl p-8">
      <div className="text-center mb-6"><Activity className="w-10 h-10 text-blue-600 mx-auto"/><h1 className="text-2xl font-bold mt-2">Reset password</h1></div>
      <label className="form-label">Email address</label>
      <input className="form-input mb-4" type="email" value={email} onChange={e=>setEmail(e.target.value)} placeholder="you@org.com"/>
      {!sent ? <button className="btn-primary w-full py-3" disabled={loading} onClick={requestCode}>{loading?'Sending…':'Send reset code'}</button> : <div className="space-y-4">
        <div><label className="form-label">6-digit OTP</label><input className="form-input" value={otp} onChange={e=>setOtp(e.target.value.replace(/\D/g,'').slice(0,6))} inputMode="numeric" maxLength={6}/></div>
        <div><label className="form-label">New password</label><input className="form-input" type="password" value={newPassword} onChange={e=>setNewPassword(e.target.value)}/></div>
        <button className="btn-primary w-full py-3" disabled={loading} onClick={reset}>{loading?'Updating…':'Reset password'}</button>
        <button className="text-sm text-blue-600 w-full" disabled={loading} onClick={requestCode}>Resend code</button>
      </div>}
      <p className="text-center text-sm mt-6"><Link to="/login" className="text-blue-600">Back to sign in</Link></p>
    </div>
  </div>
}
