import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { RotateCcw, ClipboardList } from 'lucide-react'
import { productsApi } from '../api/products'
import { useAuthStore } from '../store/authStore'

export default function InventoryReturnsPage() {
  const user = useAuthStore(s => s.user)
  const client = useQueryClient()
  const [productId, setProductId] = useState('')
  const [inventoryItemId, setInventoryItemId] = useState('')
  const [quantity, setQuantity] = useState('1')
  const [orderNumber, setOrderNumber] = useState('')
  const [reason, setReason] = useState('CUSTOMER_RETURN')
  const [condition, setCondition] = useState('RESTOCKABLE')
  const [notes, setNotes] = useState('')
  const [message, setMessage] = useState('')

  const { data: products } = useQuery({
    queryKey: ['products', 'returns'],
    queryFn: () => productsApi.list({ page: 0, size: 100 }),
  })
  const { data: batches } = useQuery({
    queryKey: ['inventory', 'return-batches', productId],
    queryFn: () => productsApi.getInventory(productId),
    enabled: !!productId,
  })
  const { data: returns = [], isLoading } = useQuery({
    queryKey: ['inventory-returns'],
    queryFn: productsApi.getReturns,
  })
  const { data: audit = [] } = useQuery({
    queryKey: ['inventory-audit'],
    queryFn: productsApi.getInventoryAudit,
  })

  const mutation = useMutation({
    mutationFn: productsApi.receiveReturn,
    onSuccess: async () => {
      setMessage('Return received. Inventory and audit history updated.')
      setQuantity('1'); setOrderNumber(''); setNotes('')
      await Promise.all([
        client.invalidateQueries({ queryKey: ['inventory'] }),
        client.invalidateQueries({ queryKey: ['inventory-returns'] }),
        client.invalidateQueries({ queryKey: ['inventory-audit'] }),
      ])
    },
    onError: (error: any) => setMessage(error?.response?.data?.message || 'Return could not be recorded. Check batch, quantity and access.'),
  })

  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    setMessage('')
    mutation.mutate({
      inventoryItemId,
      orderNumber: orderNumber.trim() || undefined,
      quantity: Number(quantity),
      reason,
      condition,
      notes: notes.trim() || undefined,
    })
  }

  return <div className="space-y-6">
    <header>
      <h1 className="text-2xl font-bold text-gray-900">Medicine Returns & Audit</h1>
      <p className="text-sm text-gray-500 mt-1">Record returned medicines, quarantine unsafe stock and review inventory history.</p>
    </header>

    <section className="card">
      <h2 className="font-semibold flex items-center gap-2 mb-4"><RotateCcw className="w-5 h-5" /> Receive a return</h2>
      <form onSubmit={submit} className="grid grid-cols-1 md:grid-cols-2 gap-4">
        <div>
          <label className="form-label">Product *</label>
          <select className="form-input" required value={productId} onChange={e => {setProductId(e.target.value);setInventoryItemId('')}}>
            <option value="">Select product</option>
            {products?.content?.map(p => <option key={p.id} value={p.id}>{p.name} ({p.sku})</option>)}
          </select>
        </div>
        <div>
          <label className="form-label">Inventory batch *</label>
          <select className="form-input" required value={inventoryItemId} onChange={e => setInventoryItemId(e.target.value)}>
            <option value="">Select batch</option>
            {batches?.map(b => <option key={b.id} value={b.id}>{b.batchNumber} — {b.productName} — Qty {b.quantityAvailable}</option>)}
          </select>
        </div>
        <div>
          <label className="form-label">Return quantity *</label>
          <input className="form-input" type="number" min="1" required value={quantity} onChange={e => setQuantity(e.target.value)} />
        </div>
        <div>
          <label className="form-label">Original order number</label>
          <input className="form-input" value={orderNumber} onChange={e => setOrderNumber(e.target.value)} placeholder="MED-ORD-..." />
        </div>
        <div>
          <label className="form-label">Reason *</label>
          <select className="form-input" value={reason} onChange={e => setReason(e.target.value)}>
            <option value="CUSTOMER_RETURN">Customer return</option>
            <option value="DAMAGED">Damaged</option>
            <option value="EXPIRED">Expired</option>
            <option value="INCORRECT_MEDICINE">Incorrect medicine</option>
            <option value="OTHER">Other</option>
          </select>
        </div>
        <div>
          <label className="form-label">Condition *</label>
          <select className="form-input" value={condition} onChange={e => setCondition(e.target.value)}>
            <option value="RESTOCKABLE">Inspected — safe to restock</option>
            <option value="QUARANTINE">Quarantine — not sellable</option>
          </select>
        </div>
        <div className="md:col-span-2">
          <label className="form-label">Notes</label>
          <textarea className="form-input" rows={2} value={notes} onChange={e => setNotes(e.target.value)} placeholder="Inspection details or reason..." />
        </div>
        {message && <p className="md:col-span-2 text-sm text-blue-700">{message}</p>}
        <div className="md:col-span-2">
          <button className="btn-primary" type="submit" disabled={mutation.isPending || !inventoryItemId || Number(quantity) < 1}>
            {mutation.isPending ? 'Saving return...' : 'Record Medicine Return'}
          </button>
        </div>
      </form>
      <p className="text-xs text-amber-700 mt-4">Damaged and expired medicines are always quarantined. Quarantined batches cannot be used for new orders.</p>
    </section>

    <section className="card">
      <h2 className="font-semibold mb-4">Return history</h2>
      {isLoading ? <p>Loading returns...</p> : <div className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead><tr className="text-left text-xs text-gray-500 border-b"><th className="py-2">Date</th><th>Product / Batch</th><th>Order</th><th>Qty</th><th>Reason</th><th>Decision</th></tr></thead>
          <tbody>{returns.map(r => <tr key={r.id} className="border-b">
            <td className="py-3">{r.createdAt ? new Date(r.createdAt).toLocaleString() : '-'}</td>
            <td>{r.productName} / {r.batchNumber}</td><td>{r.orderNumber || '-'}</td><td>{r.quantity}</td><td>{r.reason}</td><td><span className={r.decision === 'RESTOCKED' ? 'badge-green' : 'badge-amber'}>{r.decision}</span></td>
          </tr>)}
          {returns.length === 0 && <tr><td colSpan={6} className="py-6 text-center text-gray-500">No returns recorded yet.</td></tr>}</tbody>
        </table>
      </div>}
    </section>

    <section className="card">
      <h2 className="font-semibold flex items-center gap-2 mb-4"><ClipboardList className="w-5 h-5" /> Inventory audit history (latest 200)</h2>
      <div className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead><tr className="text-left text-xs text-gray-500 border-b"><th className="py-2">Date</th><th>Batch</th><th>Action</th><th>Change</th><th>Before</th><th>After</th><th>By</th></tr></thead>
          <tbody>{audit.map(a => <tr key={a.id} className="border-b">
            <td className="py-3">{a.createdAt ? new Date(a.createdAt).toLocaleString() : '-'}</td><td>{a.batchNumber}</td><td>{a.action}</td><td>{a.quantityChange > 0 ? '+' : ''}{a.quantityChange}</td><td>{a.quantityBefore}</td><td>{a.quantityAfter}</td><td>{a.performedBy || '-'}</td>
          </tr>)}
          {audit.length === 0 && <tr><td colSpan={7} className="py-6 text-center text-gray-500">No inventory audit records yet.</td></tr>}</tbody>
        </table>
      </div>
    </section>
  </div>
}
