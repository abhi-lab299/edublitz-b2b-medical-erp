import { useMemo } from 'react'
import { useQuery } from '@tanstack/react-query'
import { BarChart, Bar, CartesianGrid, XAxis, YAxis, Tooltip, ResponsiveContainer, PieChart, Pie, Cell, Legend } from 'recharts'
import { BarChart3, IndianRupee, Package, ShoppingCart, Download, RefreshCw } from 'lucide-react'
import { ordersApi } from '../api/orders'
import { productsApi } from '../api/products'
import { useAuthStore } from '../store/authStore'

const money = (value: number) => new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 0 }).format(value || 0)
const STATUS_COLORS = ['#2563eb', '#16a34a', '#d97706', '#dc2626', '#7c3aed', '#64748b', '#0891b2', '#9333ea']

export default function AnalyticsPage() {
  const role = useAuthStore(s => s.user?.role)
  const isDistributor = role === 'DISTRIBUTOR' || role === 'ADMIN'
  const ordersQuery = useQuery({
    queryKey: ['analytics', 'orders', role],
    queryFn: async () => {
      const all = []
      for (let page = 0; page < 1000; page += 1) {
        const result = isDistributor
          ? await ordersApi.getIncoming(page, 100)
          : await ordersApi.getMyOrders(page, 100)
        all.push(...result.content)
        if (result.last || result.content.length === 0) break
      }
      return { content: all, totalElements: all.length }
    },
  })
  const productsQuery = useQuery({
    queryKey: ['analytics', 'products'],
    queryFn: async () => {
      const all = []
      for (let page = 0; page < 1000; page += 1) {
        const result = await productsApi.list({ page, size: 100 })
        all.push(...result.content)
        if (result.last || result.content.length === 0) break
      }
      return { content: all, totalElements: all.length }
    },
  })
  const lowStockQuery = useQuery({ queryKey: ['analytics', 'low-stock'], queryFn: productsApi.getLowStock })
  const expiringQuery = useQuery({ queryKey: ['analytics', 'expiring'], queryFn: () => productsApi.getExpiring(90) })
  const orders = ordersQuery.data?.content ?? []
  const products = productsQuery.data?.content ?? []
  const stats = useMemo(() => {
    const statusCounts = orders.reduce<Record<string, number>>((acc, order) => {
      acc[order.status] = (acc[order.status] ?? 0) + 1
      return acc
    }, {})
    const statusData = Object.entries(statusCounts).map(([name, value]) => ({ name, value }))
    const daily = new Map<string, { date: string; orders: number; revenue: number }>()
    orders.forEach(order => {
      const date = order.createdAt ? new Date(order.createdAt).toLocaleDateString('en-IN', { day: '2-digit', month: 'short' }) : 'Unknown'
      const row = daily.get(date) ?? { date, orders: 0, revenue: 0 }
      row.orders += 1
      row.revenue += Number(order.totalAmount || 0)
      daily.set(date, row)
    })
    return {
      statusData,
      dailyData: Array.from(daily.values()).reverse(),
      totalValue: orders.reduce((sum, order) => sum + Number(order.totalAmount || 0), 0),
      paid: orders.reduce((sum, order) => sum + Number(order.invoice?.amountPaid || 0), 0),
      pending: orders.filter(order => ['PENDING', 'APPROVED', 'PROCESSING'].includes(order.status)).length,
      delivered: orders.filter(order => order.status === 'DELIVERED').length,
    }
  }, [orders])
  const loading = ordersQuery.isLoading || productsQuery.isLoading || lowStockQuery.isLoading || expiringQuery.isLoading
  const error = ordersQuery.isError || productsQuery.isError || lowStockQuery.isError || expiringQuery.isError

  const exportReport = () => {
    const header = ['Order Number','Status','Buyer','Distributor','Subtotal','GST','Total','Payment Status','Paid','Balance','Created At']
    const quote = (v: unknown) => '"' + String(v ?? '').replace(/"/g, '""') + '"'
    const rows = orders.map(o => [o.orderNumber,o.status,o.buyerOrgName ?? o.buyerOrgId,o.distributorOrgName ?? o.distributorOrgId,o.subtotal,o.gstAmount,o.totalAmount,o.invoice?.paymentStatus,o.invoice?.amountPaid,o.invoice?.balanceDue,o.createdAt])
    const csv = '\\uFEFF' + [header, ...rows].map(row => row.map(quote).join(',')).join('\\r\\n')
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8;' }))
    const a = document.createElement('a')
    a.href = url
    a.download = 'medfarma-analytics-report.csv'
    a.click()
    URL.revokeObjectURL(url)
  }

  const exportInventory = () => {
    const header = ['Product', 'SKU', 'Batch', 'Expiry Date', 'Available', 'Reserved', 'Status', 'Distributor']
    const rows = [...(lowStockQuery.data ?? []), ...(expiringQuery.data ?? [])]
      .filter((item, index, all) => all.findIndex(x => x.id === item.id) === index)
      .map(item => [item.productName, item.productSku, item.batchNumber, item.expiryDate, item.quantityAvailable, item.quantityReserved, item.status, item.distributorId])
    const quote = (v: unknown) => '"' + String(v ?? '').replace(/"/g, '""') + '"'
    const csv = '\\uFEFF' + [header, ...rows].map(row => row.map(quote).join(',')).join('\\r\\n')
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8;' }))
    const a = document.createElement('a')
    a.href = url
    a.download = 'medfarma-inventory-report.csv'
    a.click()
    URL.revokeObjectURL(url)
  }

  return <div className="space-y-6">
    <div className="flex flex-wrap items-center justify-between gap-3">
      <div><h1 className="text-2xl font-bold text-gray-900">Analytics & Reports</h1><p className="mt-1 text-sm text-gray-500">Order, revenue and inventory overview</p></div>
      <div className="flex gap-2">
        <button onClick={exportReport} disabled={!orders.length} className="btn-secondary inline-flex items-center gap-2 disabled:opacity-40"><Download className="h-4 w-4"/>Orders CSV</button>
        <button onClick={exportInventory} disabled={!((lowStockQuery.data?.length ?? 0) + (expiringQuery.data?.length ?? 0))} className="btn-secondary inline-flex items-center gap-2 disabled:opacity-40"><Download className="h-4 w-4"/>Inventory CSV</button>
        <button onClick={() => { ordersQuery.refetch(); productsQuery.refetch(); lowStockQuery.refetch(); expiringQuery.refetch() }} className="btn-secondary inline-flex items-center gap-2"><RefreshCw className="h-4 w-4"/>Refresh</button>
      </div>
    </div>
    {error && <div className="rounded-lg border border-amber-200 bg-amber-50 p-3 text-sm text-amber-800">Some report data could not be loaded. Refresh or check backend service availability.</div>}
    <div className="rounded-lg border border-blue-200 bg-blue-50 p-3 text-xs text-blue-800">Reports load all pages exposed by the APIs (up to 100,000 records per dataset). Data is limited to the currently signed-in organization's accessible records.</div>
    <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
      {[
        { label: 'Orders in report', value: loading ? '…' : ordersQuery.isError ? '—' : ordersQuery.data?.totalElements ?? 0, icon: ShoppingCart },
        { label: 'Order value', value: loading ? '…' : money(stats.totalValue), icon: IndianRupee },
        { label: 'Products listed', value: loading ? '…' : productsQuery.data?.totalElements ?? products.length, icon: Package },
        { label: 'Low stock batches', value: loading ? '…' : lowStockQuery.data?.length ?? 0, icon: BarChart3 },
      ].map(card => <div key={card.label} className="card flex items-center gap-4"><div className="rounded-xl bg-blue-50 p-3"><card.icon className="h-6 w-6 text-blue-600"/></div><div><p className="text-sm text-gray-500">{card.label}</p><p className="text-xl font-bold text-gray-900">{card.value}</p></div></div>)}
    </div>
    <div className="grid grid-cols-1 gap-6 xl:grid-cols-3">
      <section className="card xl:col-span-2"><h2 className="mb-4 font-semibold text-gray-900">Order value by creation date</h2><div className="h-72">{stats.dailyData.length ? <ResponsiveContainer width="100%" height="100%"><BarChart data={stats.dailyData}><CartesianGrid strokeDasharray="3 3"/><XAxis dataKey="date"/><YAxis/><Tooltip formatter={(v: number) => money(v)}/><Bar dataKey="revenue" name="Order value" fill="#2563eb" radius={[5,5,0,0]}/></BarChart></ResponsiveContainer> : <p className="pt-20 text-center text-sm text-gray-500">No order data available.</p>}</div></section>
      <section className="card"><h2 className="mb-4 font-semibold text-gray-900">Order status mix</h2><div className="h-72">{stats.statusData.length ? <ResponsiveContainer width="100%" height="100%"><PieChart><Pie data={stats.statusData} dataKey="value" nameKey="name" outerRadius={85} label>{stats.statusData.map((entry, index) => <Cell key={entry.name} fill={STATUS_COLORS[index % STATUS_COLORS.length]}/>)}</Pie><Tooltip/><Legend/></PieChart></ResponsiveContainer> : <p className="pt-20 text-center text-sm text-gray-500">No order data available.</p>}</div></section>
    </div>
    <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
      <div className="card"><p className="text-sm text-gray-500">Paid amount recorded</p><p className="mt-1 text-xl font-bold text-green-700">{money(stats.paid)}</p></div>
      <div className="card"><p className="text-sm text-gray-500">Orders awaiting action</p><p className="mt-1 text-xl font-bold text-amber-600">{stats.pending}</p></div>
      <div className="card"><p className="text-sm text-gray-500">Delivered orders</p><p className="mt-1 text-xl font-bold text-blue-700">{stats.delivered}</p></div>
    </div>
  </div>
}
