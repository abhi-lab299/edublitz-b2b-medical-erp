import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import toast from 'react-hot-toast'
import { UserPlus, UserRound, UserX, UserCheck } from 'lucide-react'
import { driversApi } from '../../api/drivers'
import { useAuthStore } from '../../store/authStore'

export default function DriverManagementPage() {
  const user = useAuthStore(s => s.user)
  const queryClient = useQueryClient()
  const [adminOrgId, setAdminOrgId] = useState('')
  const [form, setForm] = useState({ firstName: '', lastName: '', email: '', phone: '', password: '' })
  const isAdmin = user?.role === 'ADMIN'
  const selectedOrgId = isAdmin ? adminOrgId.trim() : user?.organizationId
  const drivers = useQuery({ queryKey: ['drivers', selectedOrgId], queryFn: () => driversApi.list(selectedOrgId), enabled: !!user && !!selectedOrgId })
  const create = useMutation({
    mutationFn: () => driversApi.create({ ...form, organizationId: isAdmin ? selectedOrgId : undefined }),
    onSuccess: () => { toast.success('Driver account created'); setForm({ firstName: '', lastName: '', email: '', phone: '', password: '' }); queryClient.invalidateQueries({ queryKey: ['drivers'] }) },
    onError: () => toast.error('Driver could not be created. Check email, organization and password.')
  })
  const toggle = useMutation({
    mutationFn: ({ id, active }: { id: string; active: boolean }) => driversApi.setActive(id, active),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['drivers'] }),
    onError: () => toast.error('Driver status could not be updated')
  })

  return (
    <div className="space-y-6">
      <div><h1 className="text-2xl font-bold text-gray-900">Driver Management</h1><p className="text-sm text-gray-500 mt-1">Create delivery accounts and control driver access.</p></div>
      <form className="card grid grid-cols-1 md:grid-cols-2 gap-3" onSubmit={e => { e.preventDefault(); create.mutate() }}>
        <h2 className="md:col-span-2 font-semibold">Add delivery driver</h2>
        {isAdmin && <input className="input md:col-span-2" placeholder="Distributor organization ID" required value={adminOrgId} onChange={e => setAdminOrgId(e.target.value)} />}
        <input className="input" placeholder="First name" required value={form.firstName} onChange={e => setForm({ ...form, firstName: e.target.value })} />
        <input className="input" placeholder="Last name" required value={form.lastName} onChange={e => setForm({ ...form, lastName: e.target.value })} />
        <input className="input" type="email" placeholder="Email address" required value={form.email} onChange={e => setForm({ ...form, email: e.target.value })} />
        <input className="input" placeholder="Phone (optional)" value={form.phone} onChange={e => setForm({ ...form, phone: e.target.value })} />
        <input className="input md:col-span-2" type="password" minLength={8} maxLength={72} placeholder="Temporary password (8–72 characters)" required value={form.password} onChange={e => setForm({ ...form, password: e.target.value })} />
        <button disabled={create.isPending} className="btn-primary md:col-span-2 flex items-center justify-center gap-2"><UserPlus className="w-4 h-4" />{create.isPending ? 'Creating…' : 'Create driver account'}</button>
      </form>
      <section className="card">
        <h2 className="font-semibold mb-4">Organization drivers</h2>
        {isAdmin && !selectedOrgId && <p className="text-sm text-amber-700 mb-3">Enter a distributor organization ID above to load and manage its drivers.</p>}
        {drivers.isLoading && <p className="text-sm text-gray-500">Loading drivers…</p>}
        {drivers.isError && <p className="text-sm text-red-600">Could not load drivers. Verify the distributor organization ID and your access.</p>}
        {!drivers.isLoading && (drivers.data?.length ?? 0) === 0 && <p className="text-sm text-gray-500">No drivers created yet.</p>}
        <div className="divide-y divide-gray-100">
          {drivers.data?.map(driver => <div key={driver.id} className="py-3 flex items-center justify-between gap-3">
            <div className="flex items-center gap-3"><UserRound className="w-5 h-5 text-slate-500" /><div><p className="font-medium">{driver.firstName} {driver.lastName}</p><p className="text-xs text-gray-500">{driver.email} {driver.phone ? '· ' + driver.phone : ''}</p>{driver.mustChangePassword && <p className="text-xs text-amber-700 mt-1">Temporary password: change required at first sign-in</p>}</div></div>
            <button onClick={() => toggle.mutate({ id: driver.id, active: !driver.active })} className={driver.active ? 'btn-secondary text-xs flex items-center gap-1' : 'btn-primary text-xs flex items-center gap-1'}>{driver.active ? <><UserX className="w-3 h-3" />Deactivate</> : <><UserCheck className="w-3 h-3" />Activate</>}</button>
          </div>)}
        </div>
      </section>
    </div>
  )
}
