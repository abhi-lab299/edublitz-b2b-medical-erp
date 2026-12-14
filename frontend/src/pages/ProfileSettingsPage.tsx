import { useEffect, useState } from 'react'
import toast from 'react-hot-toast'
import { authApi } from '../api/auth'
import { useAuthStore } from '../store/authStore'
import type { Organization } from '../types'

const emptyAddress = { street: '', city: '', state: '', pincode: '', country: 'India' }

export default function ProfileSettingsPage() {
  const user = useAuthStore(s => s.user)
  const logout = useAuthStore(s => s.logout)
  const [profile, setProfile] = useState<Organization | null>(null)
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')

  useEffect(() => {
    authApi.getOrganizationProfile().then(setProfile).catch(() => toast.error('Could not load organization profile')).finally(() => setLoading(false))
  }, [])

  const update = async () => {
    if (!profile) return
    setSaving(true)
    try {
      const saved = await authApi.updateOrganizationProfile({
        name: profile.name, address: profile.address,
        contactEmail: profile.contactEmail, contactPhone: profile.contactPhone,
        licenseNumber: profile.licenseNumber,
      })
      setProfile(saved)
      toast.success('Organization profile updated')
    } catch (err: unknown) {
      toast.error((err as { response?: { data?: { detail?: string } } })?.response?.data?.detail ?? 'Profile update failed')
    } finally { setSaving(false) }
  }

  const changePassword = async () => {
    if (!currentPassword || newPassword.length < 8) { toast.error('Enter current password and a new password of at least 8 characters'); return }
    setSaving(true)
    try {
      await authApi.changePassword(currentPassword, newPassword)
      logout()
      toast.success('Password changed. Sign in again.')
      window.location.href = '/login'
    } catch (err: unknown) {
      toast.error((err as { response?: { data?: { detail?: string } } })?.response?.data?.detail ?? 'Password change failed')
    } finally { setSaving(false) }
  }

  const field = (label: string, value: string, onChange: (v: string) => void, type = 'text', disabled = false) =>
    <div><label className="form-label">{label}</label><input className="form-input" type={type} value={value ?? ''} disabled={disabled} onChange={e=>onChange(e.target.value)}/></div>

  if (loading) return <div className="p-8 text-gray-500">Loading organization settings…</div>
  if (!profile) return <div className="rounded-xl bg-white p-6 text-red-600">Organization profile is unavailable for this account.</div>

  return <div className="max-w-4xl mx-auto space-y-6">
    <div><h1 className="text-2xl font-bold text-gray-900">Organization & Security</h1><p className="text-sm text-gray-500 mt-1">{user?.email} · {user?.role}</p></div>
    <section className="bg-white rounded-xl border p-6 space-y-4">
      <div><h2 className="text-lg font-semibold">Organization profile</h2><p className="text-xs text-gray-500">Registration number, organization type and active status are read-only.</p></div>
      {field('Organization name',profile.name,v=>setProfile({...profile,name:v}))}
      <div className="grid md:grid-cols-2 gap-4">
        {field('Contact email',profile.contactEmail,v=>setProfile({...profile,contactEmail:v}),'email')}
        {field('Contact phone',profile.contactPhone,v=>setProfile({...profile,contactPhone:v}))}
        {field('License number',profile.licenseNumber ?? '',v=>setProfile({...profile,licenseNumber:v}))}
        {field('Registration number',profile.registrationNumber,()=>{},'text',true)}
      </div>
      <h3 className="font-medium pt-2">Address</h3>
      <div className="grid md:grid-cols-2 gap-4">
        {field('Street',profile.address?.street ?? '',v=>setProfile({...profile,address:{...(profile.address ?? emptyAddress),street:v}}))}
        {field('City',profile.address?.city ?? '',v=>setProfile({...profile,address:{...(profile.address ?? emptyAddress),city:v}}))}
        {field('State',profile.address?.state ?? '',v=>setProfile({...profile,address:{...(profile.address ?? emptyAddress),state:v}}))}
        {field('PIN code',profile.address?.pincode ?? '',v=>setProfile({...profile,address:{...(profile.address ?? emptyAddress),pincode:v}}))}
      </div>
      <button onClick={update} disabled={saving} className="btn-primary px-5 py-2">{saving?'Saving…':'Save organization profile'}</button>
    </section>
    <section className="bg-white rounded-xl border p-6 space-y-4">
      <div><h2 className="text-lg font-semibold">Change password</h2><p className="text-xs text-gray-500">Changing password signs you out and revokes the refresh token.</p></div>
      {field('Current password',currentPassword,setCurrentPassword,'password')}
      {field('New password (minimum 8 characters)',newPassword,setNewPassword,'password')}
      <button onClick={changePassword} disabled={saving} className="btn-primary px-5 py-2">Update password</button>
    </section>
  </div>
}
