import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { MapPin, Truck, PackageCheck, RefreshCw } from 'lucide-react'
import toast from 'react-hot-toast'
import { ordersApi } from '../../api/orders'
import type { Order } from '../../types'

export default function DriverDashboard() {
  const [sharingOrder, setSharingOrder] = useState<string | null>(null)
  const assigned = useQuery({ queryKey: ['driver', 'assigned'], queryFn: () => ordersApi.getAssignedDriverOrders(0), refetchInterval: 30000 })
  const available = useQuery({ queryKey: ['driver', 'available'], queryFn: () => ordersApi.getAvailableDriverOrders(0), refetchInterval: 30000 })

  const claim = async (order: Order) => {
    try {
      await ordersApi.claimDelivery(order.id)
      await Promise.all([assigned.refetch(), available.refetch()])
      toast.success('Delivery order assigned to you')
    } catch {
      toast.error('Could not claim this order. It may have been claimed by another driver.')
    }
  }

  const shareLocation = (order: Order) => {
    if (!navigator.geolocation) {
      toast.error('GPS is not supported by this browser')
      return
    }
    setSharingOrder(order.id)
    navigator.geolocation.getCurrentPosition(async position => {
      try {
        await ordersApi.updateTrackingLocation(order.id, {
          latitude: position.coords.latitude,
          longitude: position.coords.longitude,
          accuracyMeters: position.coords.accuracy,
          speedMetersPerSecond: position.coords.speed ?? undefined,
          headingDegrees: position.coords.heading ?? undefined,
          recordedAt: new Date().toISOString(),
        })
        toast.success('GPS location shared')
      } catch {
        toast.error('Location could not be shared. Check that the order is dispatched and assigned to you.')
      } finally {
        setSharingOrder(null)
      }
    }, error => {
      setSharingOrder(null)
      toast.error(error.message || 'Allow location permission to share GPS')
    }, { enableHighAccuracy: true, timeout: 15000, maximumAge: 5000 })
  }

  const assignedOrders = assigned.data?.content ?? []
  const availableOrders = available.data?.content ?? []

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold text-gray-900">Driver Dashboard</h1>
          <p className="text-sm text-gray-500 mt-1">Claim deliveries and share live GPS location while in transit.</p>
        </div>
        <button onClick={() => { assigned.refetch(); available.refetch() }} className="btn-secondary flex items-center gap-2">
          <RefreshCw className="w-4 h-4" /> Refresh
        </button>
      </div>

      <section className="card">
        <h2 className="font-semibold text-gray-900 mb-3 flex items-center gap-2"><Truck className="w-5 h-5" /> My assigned deliveries</h2>
        {assignedOrders.length === 0 && <p className="text-sm text-gray-500 py-4">No deliveries assigned yet.</p>}
        <div className="divide-y divide-gray-100">
          {assignedOrders.map(order => (
            <div key={order.id} className="py-4 flex flex-wrap items-center justify-between gap-3">
              <div>
                <p className="font-semibold">{order.orderNumber}</p>
                <p className="text-sm text-gray-500">{order.buyerOrgName ?? order.buyerOrgId} · {order.shippingAddress}</p>
                <p className="text-xs text-gray-500 mt-1">Status: {order.status}</p>
              </div>
              {order.status === 'DISPATCHED' && (
                <button disabled={sharingOrder === order.id} onClick={() => shareLocation(order)} className="btn-primary flex items-center gap-2">
                  <MapPin className="w-4 h-4" /> {sharingOrder === order.id ? 'Sharing…' : 'Share GPS'}
                </button>
              )}
              {order.status !== 'DISPATCHED' && <span className="text-xs text-gray-500">GPS sharing starts after dispatch</span>}
            </div>
          ))}
        </div>
      </section>

      <section className="card">
        <h2 className="font-semibold text-gray-900 mb-3 flex items-center gap-2"><PackageCheck className="w-5 h-5" /> Approved orders available to claim</h2>
        {availableOrders.length === 0 && <p className="text-sm text-gray-500 py-4">No approved deliveries are available.</p>}
        <div className="divide-y divide-gray-100">
          {availableOrders.map(order => (
            <div key={order.id} className="py-4 flex flex-wrap items-center justify-between gap-3">
              <div>
                <p className="font-semibold">{order.orderNumber}</p>
                <p className="text-sm text-gray-500">{order.buyerOrgName ?? order.buyerOrgId} · {order.items?.length ?? 0} item(s)</p>
              </div>
              <button onClick={() => claim(order)} className="btn-primary">Claim delivery</button>
            </div>
          ))}
        </div>
      </section>
    </div>
  )
}
