import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { MapPin, Truck, PackageCheck, RefreshCw, Square } from 'lucide-react'
import toast from 'react-hot-toast'
import { ordersApi } from '../../api/orders'
import type { Order } from '../../types'

const LOCATION_INTERVAL_MS = 15000

export default function DriverDashboard() {
  const [sharingOrder, setSharingOrder] = useState<string | null>(null)
  const watchIdRef = useRef<number | null>(null)
  const lastSentAtRef = useRef(0)
  const assigned = useQuery({ queryKey: ['driver', 'assigned'], queryFn: () => ordersApi.getAssignedDriverOrders(0), refetchInterval: 30000 })
  const available = useQuery({ queryKey: ['driver', 'available'], queryFn: () => ordersApi.getAvailableDriverOrders(0), refetchInterval: 30000 })

  const stopLocationSharing = (showToast = true) => {
    if (watchIdRef.current !== null && navigator.geolocation) {
      navigator.geolocation.clearWatch(watchIdRef.current)
      watchIdRef.current = null
    }
    setSharingOrder(null)
    lastSentAtRef.current = 0
    if (showToast) toast.success('Live GPS sharing stopped')
  }

  useEffect(() => () => {
    if (watchIdRef.current !== null && navigator.geolocation) {
      navigator.geolocation.clearWatch(watchIdRef.current)
    }
  }, [])

  const claim = async (order: Order) => {
    try {
      await ordersApi.claimDelivery(order.id)
      await Promise.all([assigned.refetch(), available.refetch()])
      toast.success('Delivery order assigned to you')
    } catch {
      toast.error('Could not claim this order. It may have been claimed by another driver.')
    }
  }

  const toggleLocationSharing = (order: Order) => {
    if (sharingOrder === order.id) {
      stopLocationSharing()
      return
    }
    if (sharingOrder) stopLocationSharing(false)
    if (!window.isSecureContext) {
      toast.error('Live GPS requires HTTPS. Open MedFarma using its secure HTTPS address.')
      return
    }
    if (!navigator.geolocation) {
      toast.error('GPS is not supported by this browser')
      return
    }

    setSharingOrder(order.id)
    lastSentAtRef.current = 0
    toast('Live GPS sharing started. Keep this dashboard open during delivery.', { icon: '📍' })

    watchIdRef.current = navigator.geolocation.watchPosition(async position => {
      const now = Date.now()
      if (now - lastSentAtRef.current < LOCATION_INTERVAL_MS) return
      lastSentAtRef.current = now
      try {
        await ordersApi.updateTrackingLocation(order.id, {
          latitude: position.coords.latitude,
          longitude: position.coords.longitude,
          accuracyMeters: position.coords.accuracy,
          speedMetersPerSecond: position.coords.speed ?? undefined,
          headingDegrees: position.coords.heading ?? undefined,
          recordedAt: new Date(position.timestamp).toISOString(),
        })
      } catch {
        stopLocationSharing(false)
        toast.error('GPS update failed. Confirm the order is dispatched and assigned to you.')
      }
    }, error => {
      stopLocationSharing(false)
      toast.error(error.message || 'Location permission is required for GPS sharing')
    }, { enableHighAccuracy: true, timeout: 20000, maximumAge: 5000 })
  }

  const assignedOrders = assigned.data?.content ?? []
  const availableOrders = available.data?.content ?? []

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold text-gray-900">Driver Dashboard</h1>
          <p className="text-sm text-gray-500 mt-1">Claim deliveries and stream GPS updates every 15 seconds while this dashboard remains open.</p>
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
                <button onClick={() => toggleLocationSharing(order)} className={sharingOrder === order.id ? 'btn-secondary flex items-center gap-2' : 'btn-primary flex items-center gap-2'}>
                  {sharingOrder === order.id ? <><Square className="w-4 h-4" /> Stop GPS sharing</> : <><MapPin className="w-4 h-4" /> Start live GPS</>}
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
