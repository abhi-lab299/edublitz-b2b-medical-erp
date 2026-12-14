import { useState } from 'react'
import { useNavigate, Link } from 'react-router-dom'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import toast from 'react-hot-toast'
import { Activity } from 'lucide-react'
import { authApi } from '../../api/auth'

const schema = z.object({
  firstName: z.string().min(1, 'First name is required'),
  lastName: z.string().min(1, 'Last name is required'),
  email: z.string().email('Valid email is required'),
  password: z.string().min(8, 'Password must be at least 8 characters'),
  phone: z.string().optional(),
  role: z.enum(['ADMIN', 'DISTRIBUTOR', 'HOSPITAL']),
  organizationId: z.string().min(1, 'Organization ID is required'),
})

type FormData = z.infer<typeof schema>

export default function RegisterPage() {
  const navigate = useNavigate()
  const [loading, setLoading] = useState(false)
  const [pendingEmail, setPendingEmail] = useState('')
  const [otp, setOtp] = useState('')

  const { register, handleSubmit, formState: { errors } } = useForm<FormData>({
    resolver: zodResolver(schema),
    defaultValues: { role: 'HOSPITAL' },
  })

  const onSubmit = async (data: FormData) => {
    setLoading(true)
    try {
      await authApi.register(data)
      setPendingEmail(data.email.trim().toLowerCase())
      await authApi.sendVerificationOtp(data.email)
      toast.success('Account created. Check your email for the verification code.')
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { detail?: string } } })
        ?.response?.data?.detail ?? (pendingEmail ? 'Account created, but the OTP could not be sent. Use Resend code.' : 'Registration failed')
      toast.error(msg)
    } finally {
      setLoading(false)
    }
  }

  const verify = async () => {
    if (!/^\\d{6}$/.test(otp)) { toast.error('Enter the 6-digit OTP'); return }
    setLoading(true)
    try {
      await authApi.verifyEmail(pendingEmail, otp)
      toast.success('Email verified. You can now sign in.')
      navigate('/login')
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { detail?: string } } })?.response?.data?.detail ?? 'Verification failed'
      toast.error(msg)
    } finally { setLoading(false) }
  }

  return (
    <div className="min-h-screen bg-gradient-to-br from-slate-900 to-blue-900 flex items-center justify-center p-4">
      <div className="w-full max-w-md">
        <div className="text-center mb-8">
          <div className="inline-flex items-center justify-center w-16 h-16 bg-blue-500 rounded-2xl mb-4">
            <Activity className="w-8 h-8 text-white" />
          </div>
          <h1 className="text-2xl font-bold text-white">MedERP</h1>
          <p className="text-slate-400 text-sm mt-1">Create your account</p>
        </div>

        <div className="bg-white rounded-2xl shadow-xl p-8">
          <h2 className="text-xl font-semibold text-gray-900 mb-6">{pendingEmail ? 'Verify your email' : 'Create account'}</h2>

          {pendingEmail ? (
            <div className="space-y-4">
              <p className="text-sm text-gray-600">Enter the 6-digit code sent to <strong>{pendingEmail}</strong>.</p>
              <input value={otp} onChange={e => setOtp(e.target.value.replace(/\\D/g, '').slice(0, 6))} inputMode="numeric" maxLength={6} className="form-input tracking-[0.4em] text-center text-xl" placeholder="000000" />
              <button type="button" onClick={verify} disabled={loading} className="btn-primary w-full py-3">{loading ? 'Verifying…' : 'Verify email'}</button>
              <button type="button" onClick={async () => { setLoading(true); try { await authApi.sendVerificationOtp(pendingEmail); toast.success('A new code has been sent') } catch { toast.error('Could not resend code') } finally { setLoading(false) } }} disabled={loading} className="w-full text-sm text-blue-600">Resend code</button>
            </div>
          ) : <form onSubmit={handleSubmit(onSubmit)} className="space-y-4">
            <div className="grid grid-cols-2 gap-4">
              <div>
                <label className="form-label">First name</label>
                <input {...register('firstName')} className="form-input" placeholder="John" />
                {errors.firstName && <p className="form-error">{errors.firstName.message}</p>}
              </div>
              <div>
                <label className="form-label">Last name</label>
                <input {...register('lastName')} className="form-input" placeholder="Doe" />
                {errors.lastName && <p className="form-error">{errors.lastName.message}</p>}
              </div>
            </div>

            <div>
              <label className="form-label">Email</label>
              <input {...register('email')} type="email" className="form-input" placeholder="you@org.com" />
              {errors.email && <p className="form-error">{errors.email.message}</p>}
            </div>

            <div>
              <label className="form-label">Password</label>
              <input {...register('password')} type="password" className="form-input" placeholder="Min. 8 characters" />
              {errors.password && <p className="form-error">{errors.password.message}</p>}
            </div>

            <div>
              <label className="form-label">Phone (optional)</label>
              <input {...register('phone')} type="tel" className="form-input" placeholder="+91 98765 43210" />
            </div>

            <div>
              <label className="form-label">Role</label>
              <select {...register('role')} className="form-input">
                <option value="HOSPITAL">Hospital</option>
                <option value="DISTRIBUTOR">Distributor</option>
                <option value="ADMIN">Admin</option>
              </select>
              {errors.role && <p className="form-error">{errors.role.message}</p>}
            </div>

            <div>
              <label className="form-label">Organization ID</label>
              <input
                {...register('organizationId')}
                className="form-input"
                placeholder="Your organization's ID"
              />
              {errors.organizationId && <p className="form-error">{errors.organizationId.message}</p>}
            </div>

            <button type="submit" disabled={loading} className="btn-primary w-full py-3">
              {loading ? 'Creating account…' : 'Create account'}
            </button>
          </form>}

          <p className="mt-6 text-center text-sm text-gray-600">
            Already have an account?{' '}
            <Link to="/login" className="text-blue-600 font-medium hover:underline">Sign in</Link>
          </p>
        </div>
      </div>
    </div>
  )
}
