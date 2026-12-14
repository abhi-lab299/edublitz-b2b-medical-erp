import { useEffect, useMemo, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { MapPin, Navigation, Radio, RadioTower } from 'lucide-react'
import { ordersApi } from '../api/orders'
import { useAuthStore } from '../store/authStore'
import toast from 'react-hot-toast'

export default function DeliveryTrackingPanel({ orderId, orderStatus, canShareGps }: {
  orderId: string
  orderStatus: string
  canShareGps: boolean
}) {
  const role = useAuthStore(s => s.user?.role)
  const queryClient = useQueryClient()
  const [sharing, setSharing] = useState(false)
  const [gpsError, setGpsError] = useState('')
  const [lastSent, setLastSent] = useState<string | null>(null)
  const [watchId, setWatchId] = useState<number | null>(null)

  const { data: points = [] } = useQuery({
    queryKey: ['tracking', orderId],
    queryFn: () => ordersApi.getTracking(orderId),
    enabled: orderStatus === 'DISPATCHED',
    refetchInterval: orderStatus === 'DISPATCHED' ? 10000 : false,
  })

  const latest = points.length ? points[points.length - 1] : undefined
  const mapUrl = useMemo(() => {
    if (!latest) return ''
    const pad = 0.008
    const bbox = [latest.longitude - pad, latest.latitude - pad, latest.longitude + pad, latest.latitude + pad].join('%2C')
    return `https://www.openstreetmap.org/export/embed.html?bbox=${bbox}&layer=mapnik&marker=${latest.latitude}%2C${latest.longitude}`
  }, [latest])

  useEffect(() => () => {
    if (watchId !== null) navigator.geolocation?.clearWatch(watchId)
  }, [watchId])

  const startSharing = () => {
    if (!navigator.geolocation) {
      setGpsError('Is browser mein GPS supported nahi hai.')
      return
    }
    if (!window.isSecureContext) {
      setGpsError('GPS ke liye HTTPS connection zaroori hai.')
      return
    }
    setGpsError('')
    const id = navigator.geolocation.watchPosition(async position => {
      try {
        await ordersApi.updateTrackingLocation(orderId, {
          latitude: position.coords.latitude,
          longitude: position.coords.longitude,
          accuracyMeters: position.coords.accuracy,
          speedMetersPerSecond: position.coords.speed ?? undefined,
          headingDegrees: position.coords.heading ?? undefined,
          recordedAt: new Date(position.timestamp).toISOString(),
        })
        setLastSent(new Date().toLocaleTimeString())
        queryClient.invalidateQueries({ queryKey: ['tracking', orderId] })
      } catch {
        setGpsError('GPS update server par nahi bheja ja saka. Network/login check karein.')
      }
    }, error => {
      setGpsError(error.code === error.PERMISSION_DENIED
        ? 'Location permission deny hai. Browser settings mein location allow karein.'
        : 'GPS location nahi mil rahi. Phone ka Location/GPS on karein.')
      setSharing(false)
      setWatchId(null)
    }, { enableHighAccuracy: true, maximumAge: 5000, timeout: 20000 })
    setWatchId(id)
    setSharing(true)
    toast.success('GPS sharing start ho gayi')
  }

  const stopSharing = () => {
    if (watchId !== null) navigator.geolocation.clearWatch(watchId)
    setWatchId(null)
    setSharing(false)
    toast.success('GPS sharing band kar di')
  }

  if (orderStatus !== 'DISPATCHED' && orderStatus !== 'DELIVERED') return null

  return <section className="card space-y-4">
    <div className="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h3 className="font-semibold text-gray-900 flex items-center gap-2"><MapPin className="w-5 h-5 text-blue-600" /> Live Delivery Tracking</h3>
        <p className="text-xs text-gray-500 mt-1">Location updates refresh automatically every 10 seconds.</p>
      </div>
      {canShareGps && role !== 'HOSPITAL' && orderStatus === 'DISPATCHED' && (
        <button onClick={sharing ? stopSharing : startSharing} className={sharing ? 'btn-danger flex items-center gap-2' : 'btn-primary flex items-center gap-2'}>
          {sharing ? <Radio className="w-4 h-4" /> : <RadioTower className="w-4 h-4" />}
          {sharing ? 'Stop GPS Sharing' : 'Start GPS Sharing'}
        </button>
      )}
    </div>
    {gpsError && <p className="rounded-lg bg-red-50 border border-red-200 p-3 text-sm text-red-700">{gpsError}</p>}
    {canShareGps && lastSent && <p className="text-xs text-green-700">Last GPS update sent: {lastSent}</p>}
    {latest ? <>
      <div className="h-72 overflow-hidden rounded-lg border">
        <iframe title="Delivery location map" src={mapUrl} className="w-full h-full border-0" loading="lazy" />
      </div>
      <div className="grid grid-cols-2 md:grid-cols-3 gap-3 text-sm">
        <div className="rounded-lg bg-gray-50 p-3"><p className="text-gray-500 text-xs">Latitude</p><p className="font-medium">{latest.latitude.toFixed(6)}</p></div>
        <div className="rounded-lg bg-gray-50 p-3"><p className="text-gray-500 text-xs">Longitude</p><p className="font-medium">{latest.longitude.toFixed(6)}</p></div>
        <div className="rounded-lg bg-gray-50 p-3"><p className="text-gray-500 text-xs">Last update</p><p className="font-medium">{new Date(latest.recordedAt).toLocaleString()}</p></div>
      </div>
      <a className="text-sm text-blue-600 inline-flex items-center gap-1" target="_blank" rel="noreferrer" href={`https://www.openstreetmap.org/?mlat=${latest.latitude}&mlon=${latest.longitude}#map=16/${latest.latitude}/${latest.longitude}`}><Navigation className="w-4 h-4" /> Open larger map</a>
    </> : <div className="rounded-lg bg-amber-50 border border-amber-200 p-4 text-sm text-amber-800">
      Abhi GPS location receive nahi hui. Distributor ko order page se GPS sharing start karni hogi.
    </div>}
  </section>
}
