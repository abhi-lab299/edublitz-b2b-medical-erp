import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { useParams, useNavigate } from 'react-router-dom'
import {
  ArrowLeft,
  CheckCircle,
  XCircle,
  Truck,
  Package,
  Upload,
  Eye,
  Download,
  FileText,
} from 'lucide-react'
import { ordersApi } from '../api/orders'
import DeliveryTrackingPanel from '../components/DeliveryTrackingPanel'
import { useAuthStore } from '../store/authStore'
import { statusBadge, statusLabel } from '../utils/orderStatus'
import { format } from 'date-fns'
import toast from 'react-hot-toast'

export default function OrderDetailPage() {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const user = useAuthStore(s => s.user)
  const queryClient = useQueryClient()

  const [selectedFile, setSelectedFile] = useState<File | null>(null)
  const [uploadProgress, setUploadProgress] = useState(0)
  const [uploadError, setUploadError] = useState('')
  const [paymentAmount, setPaymentAmount] = useState('')
  const [paymentMethod, setPaymentMethod] = useState('UPI')
  const [paymentReference, setPaymentReference] = useState('')
  const [paymentNotes, setPaymentNotes] = useState('')

  const { data: order, isLoading } = useQuery({
    queryKey: ['order', id],
    queryFn: () => ordersApi.getById(id!),
    enabled: !!id,
  })

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['order', id] })
    queryClient.invalidateQueries({ queryKey: ['orders'] })
  }

  const paymentMutation = useMutation({
    mutationFn: () => {
      const amount = Number(paymentAmount)
      if (!id || !Number.isFinite(amount) || amount <= 0) throw new Error('Enter a valid payment amount')
      return ordersApi.recordPayment(id, { amount, paymentMethod, referenceNumber: paymentReference.trim() || undefined, notes: paymentNotes.trim() || undefined })
    },
    onSuccess: () => {
      toast.success('Payment recorded')
      setPaymentAmount('')
      setPaymentReference('')
      setPaymentNotes('')
      invalidate()
    },
    onError: () => toast.error('Payment could not be recorded. Check the amount and outstanding balance.'),
  })

  const downloadInvoice = async () => {
    if (!id) return
    try {
      const blob = await ordersApi.downloadInvoice(id)
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = `${order?.invoice?.invoiceNumber || 'MedFarma-Invoice'}.pdf`
      document.body.appendChild(link)
      link.click()
      link.remove()
      setTimeout(() => URL.revokeObjectURL(url), 60000)
    } catch {
      toast.error('Invoice PDF is not available yet')
    }
  }

  // Upload prescription
  const uploadMutation = useMutation({
    mutationFn: () => {
      if (!selectedFile || !id) {
        throw new Error('Please select a prescription file')
      }

      setUploadError('')
      setUploadProgress(0)

      return ordersApi.uploadPrescription(
        id,
        selectedFile,
        percentage => setUploadProgress(percentage)
      )
    },

    onSuccess: () => {
      toast.success('Prescription uploaded successfully')
      setSelectedFile(null)
      setUploadProgress(100)
      setUploadError('')
      invalidate()
    },

    onError: () => {
      setUploadError(
        'Prescription upload failed. Your order is saved. Select the file again or retry the upload.'
      )
      toast.error('Failed to upload prescription. Please retry.')
    },
  })

  // Fetch prescription
  const fetchPrescription = async () => {
    if (!id) {
      throw new Error('Order ID missing')
    }

    return ordersApi.getPrescription(id)
  }

  // View prescription
  const viewPrescription = async () => {
    const newWindow = window.open('', '_blank')

    try {
      const blob = await fetchPrescription()
      const url = URL.createObjectURL(blob)

      if (newWindow) {
        newWindow.location.href = url
        setTimeout(() => URL.revokeObjectURL(url), 60000)
      } else {
        URL.revokeObjectURL(url)
        toast.error('Your browser blocked the new tab. Allow pop-ups and try again.')
      }
    } catch {
      newWindow?.close()
      toast.error('Prescription not found or unable to open')
    }
  }

  // Download prescription
  const downloadPrescription = async () => {
    try {
      const blob = await fetchPrescription()
      const url = URL.createObjectURL(blob)

      const link = document.createElement('a')
      link.href = url
      link.download = order?.prescription?.fileName || 'prescription'
      document.body.appendChild(link)
      link.click()
      link.remove()

      setTimeout(() => URL.revokeObjectURL(url), 60000)

      toast.success('Prescription download started')
    } catch {
      toast.error('Unable to download prescription')
    }
  }

  // Approve order
  const approveMutation = useMutation({
    mutationFn: () => ordersApi.approve(id!),
    onSuccess: () => {
      toast.success('Order approved')
      invalidate()
    },
    onError: () => toast.error('Failed to approve order'),
  })

  // Reject order
  const rejectMutation = useMutation({
    mutationFn: () => ordersApi.reject(id!, 'Rejected by distributor'),
    onSuccess: () => {
      toast.success('Order rejected')
      invalidate()
    },
    onError: () => toast.error('Failed to reject order'),
  })

  const claimDeliveryMutation = useMutation({
    mutationFn: () => ordersApi.claimDelivery(id!),
    onSuccess: () => {
      toast.success('You are assigned to deliver this order')
      invalidate()
    },
    onError: () => toast.error('Could not claim this delivery. It may already be assigned.')
  })

  // Dispatch order
  const dispatchMutation = useMutation({
    mutationFn: () => ordersApi.dispatch(id!, `TRK-${Date.now()}`),
    onSuccess: () => {
      toast.success('Order dispatched')
      invalidate()
    },
    onError: () => toast.error('Failed to dispatch order'),
  })

  // Confirm delivery
  const deliverMutation = useMutation({
    mutationFn: () => ordersApi.confirmDelivery(id!),
    onSuccess: () => {
      toast.success('Delivery confirmed')
      invalidate()
    },
    onError: () => toast.error('Failed to confirm delivery'),
  })

  // File validation
  const handleFileChange = (
    event: React.ChangeEvent<HTMLInputElement>
  ) => {
    const file = event.target.files?.[0]

    if (!file) {
      setSelectedFile(null)
      return
    }

    const allowedTypes = [
      'application/pdf',
      'image/jpeg',
      'image/png',
    ]

    if (!allowedTypes.includes(file.type)) {
      toast.error('Only PDF, JPG and PNG files are allowed')
      event.target.value = ''
      setSelectedFile(null)
      return
    }

    if (file.size > 10 * 1024 * 1024) {
      toast.error('File size must be less than 10 MB')
      event.target.value = ''
      setSelectedFile(null)
      return
    }

    setSelectedFile(file)
    setUploadProgress(0)
    setUploadError('')
  }

  // Format file size
  const formatFileSize = (bytes: number) => {
    if (bytes < 1024) return `${bytes} B`

    if (bytes < 1024 * 1024) {
      return `${(bytes / 1024).toFixed(1)} KB`
    }

    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
  }

  if (isLoading) {
    return (
      <div className="animate-pulse space-y-4">
        <div className="h-8 bg-gray-200 rounded w-1/3" />
        <div className="card h-64 bg-gray-100" />
      </div>
    )
  }

  if (!order) {
    return (
      <div className="text-center py-12 text-gray-500">
        Order not found
      </div>
    )
  }

  const isDistributor =
    user?.role === 'DISTRIBUTOR' || user?.role === 'ADMIN'

  const isHospital = user?.role === 'HOSPITAL'

  const hasPrescription = !!order.prescription?.fileId

  return (
    <div className="space-y-6 max-w-4xl">

      {/* Header */}
      <div className="flex items-center gap-4">
        <button
          onClick={() => navigate(-1)}
          className="p-2 hover:bg-gray-100 rounded-lg"
        >
          <ArrowLeft className="w-5 h-5 text-gray-600" />
        </button>

        <div>
          <h1 className="text-2xl font-bold text-gray-900">
            {order.orderNumber}
          </h1>

          <p className="text-gray-500 text-sm mt-0.5">
            Created {format(new Date(order.createdAt), 'dd MMM yyyy, HH:mm')}
          </p>
        </div>

        <span className={`ml-auto ${statusBadge[order.status]} text-sm px-3 py-1`}>
          {statusLabel[order.status]}
        </span>
      </div>

      {/* Action buttons */}
      {isDistributor && order.status === 'PENDING' && (
        <div className="flex gap-3">
          <button
            onClick={() => approveMutation.mutate()}
            disabled={approveMutation.isPending || rejectMutation.isPending}
            className="btn-primary flex items-center gap-2"
          >
            <CheckCircle className="w-4 h-4" />
            Approve Order
          </button>

          <button
            onClick={() => rejectMutation.mutate()}
            disabled={rejectMutation.isPending || approveMutation.isPending}
            className="btn-danger flex items-center gap-2"
          >
            <XCircle className="w-4 h-4" />
            Reject
          </button>
        </div>
      )}

      {user?.role === 'DISTRIBUTOR' && order.status === 'APPROVED' && (
        <div className="flex flex-wrap items-center gap-3">
          {!order.assignedDriverUserId ? (
            <button
              onClick={() => claimDeliveryMutation.mutate()}
              disabled={claimDeliveryMutation.isPending}
              className="btn-secondary flex items-center gap-2"
            >
              <Truck className="w-4 h-4" />
              {claimDeliveryMutation.isPending ? 'Assigning...' : 'Claim Delivery'}
            </button>
          ) : (
            <p className="text-sm text-gray-600">
              Delivery operator assigned: {order.assignedDriverUserId === user?.id ? 'You' : order.assignedDriverUserId}
            </p>
          )}
        </div>
      )}

      {isDistributor && order.status === 'APPROVED' && (
        <button
          onClick={() => dispatchMutation.mutate()}
          disabled={dispatchMutation.isPending}
          className="btn-primary flex items-center gap-2"
        >
          <Truck className="w-4 h-4" />
          Mark as Dispatched
        </button>
      )}

      {isHospital && order.status === 'DISPATCHED' && (
        <button
          onClick={() => deliverMutation.mutate()}
          disabled={deliverMutation.isPending}
          className="btn-primary flex items-center gap-2"
        >
          <CheckCircle className="w-4 h-4" />
          Confirm Delivery
        </button>
      )}

      {/* Prescription Section */}
      <div className="card space-y-4">
        <h3 className="font-semibold text-gray-900">
          Prescription
        </h3>

        {/* Uploaded prescription */}
        {hasPrescription && (
          <div className="border border-green-200 bg-green-50 rounded-lg p-4 space-y-3">
            <div className="flex items-start gap-3">
              <FileText className="w-6 h-6 text-green-600 shrink-0" />

              <div className="min-w-0 flex-1">
                <p className="text-sm font-medium text-gray-900 break-all">
                  {order.prescription?.fileName}
                </p>

                <p className="text-xs text-gray-500 mt-1">
                  {formatFileSize(order.prescription?.fileSize ?? 0)}
                  {' · '}
                  {order.prescription?.contentType}
                </p>

                {order.prescription?.uploadedAt && (
                  <p className="text-xs text-gray-500 mt-1">
                    Uploaded on{' '}
                    {format(
                      new Date(order.prescription.uploadedAt),
                      'dd MMM yyyy, HH:mm'
                    )}
                  </p>
                )}

                <p className="text-xs text-green-700 font-medium mt-2">
                  ✓ Prescription uploaded successfully
                </p>
              </div>
            </div>

            <div className="flex flex-wrap gap-3">
              <button
                onClick={viewPrescription}
                className="btn-secondary flex items-center gap-2"
              >
                <Eye className="w-4 h-4" />
                View Prescription
              </button>

              <button
                onClick={downloadPrescription}
                className="btn-primary flex items-center gap-2"
              >
                <Download className="w-4 h-4" />
                Download Prescription
              </button>
            </div>
          </div>
        )}

        {/* Hospital upload */}
        {isHospital && !hasPrescription && order.status === 'PENDING' && (
          <div className="space-y-3">
            <p className="text-sm text-gray-500">
              No prescription uploaded yet. Select your prescription file.
              Accepted formats: PDF, JPG and PNG. Maximum size: 10 MB.
            </p>

            <input
              type="file"
              accept=".pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png"
              onChange={handleFileChange}
              disabled={uploadMutation.isPending}
              className="block w-full text-sm text-gray-600 border rounded-lg p-3"
            />

            {selectedFile && (
              <p className="text-sm text-gray-600 break-all">
                Selected: {selectedFile.name}
              </p>
            )}

            {/* Upload progress */}
            {uploadMutation.isPending && (
              <div className="space-y-2">
                <div className="flex justify-between text-sm">
                  <span className="text-blue-600">
                    Uploading prescription...
                  </span>

                  <span className="font-semibold">
                    {uploadProgress}%
                  </span>
                </div>

                <div className="w-full bg-gray-200 rounded-full h-2.5">
                  <div
                    className="bg-blue-600 h-2.5 rounded-full transition-all duration-200"
                    style={{ width: `${uploadProgress}%` }}
                  />
                </div>
              </div>
            )}

            {/* Upload error */}
            {uploadError && (
              <div className="rounded-lg border border-red-200 bg-red-50 p-3">
                <p className="text-sm font-medium text-red-700">
                  {uploadError}
                </p>
              </div>
            )}

            {/* Upload button */}
            <button
              onClick={() => uploadMutation.mutate()}
              disabled={!selectedFile || uploadMutation.isPending}
              className="btn-primary flex items-center gap-2 disabled:opacity-50"
            >
              <Upload className="w-4 h-4" />

              {uploadMutation.isPending
                ? `Uploading... ${uploadProgress}%`
                : uploadError
                  ? 'Retry Upload'
                  : 'Upload Prescription'}
            </button>
          </div>
        )}

        {/* No prescription available */}
        {!hasPrescription && (
          <p className="text-sm text-gray-500">
            {isDistributor
              ? 'The hospital has not uploaded a prescription for this order.'
              : isHospital
                ? order.status !== 'PENDING'
                  ? 'Prescription upload is not available for this order status.'
                  : ''
                : 'Prescription access is not available for this account.'}
          </p>
        )}

        {!isHospital && !isDistributor && (
          <p className="text-sm text-gray-500">
            Prescription access is not available for this account.
          </p>
        )}
      </div>

      <DeliveryTrackingPanel
        orderId={id!}
        orderStatus={order.status}
        canShareGps={user?.role === 'ADMIN' || order.assignedDriverUserId === user?.id || order.dispatchedByUserId === user?.id}
      />

      {/* Order information and invoice */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">

        {/* Order information */}
        <div className="card space-y-4">
          <h3 className="font-semibold text-gray-900">
            Order Details
          </h3>

          <div className="space-y-2 text-sm">
            <div className="flex justify-between">
              <span className="text-gray-500">Buyer</span>
              <span className="font-medium">
                {order.buyerOrgName ?? order.buyerOrgId}
              </span>
            </div>

            <div className="flex justify-between">
              <span className="text-gray-500">Distributor</span>
              <span className="font-medium">
                {order.distributorOrgName ?? order.distributorOrgId}
              </span>
            </div>

            <div className="flex justify-between">
              <span className="text-gray-500">Placed by</span>
              <span className="font-medium">
                {order.createdByEmail}
              </span>
            </div>

            <div className="flex justify-between">
              <span className="text-gray-500">Shipping to</span>
              <span className="font-medium text-right max-w-[200px]">
                {order.shippingAddress}
              </span>
            </div>

            {order.trackingNumber && (
              <div className="flex justify-between">
                <span className="text-gray-500">Tracking</span>
                <span className="font-mono font-medium text-blue-600">
                  {order.trackingNumber}
                </span>
              </div>
            )}
          </div>
        </div>

        {/* Invoice */}
        <div className="card space-y-4">
          <h3 className="font-semibold text-gray-900">
            {order.invoice
              ? `Invoice ${order.invoice.invoiceNumber}`
              : 'Billing Summary'}
          </h3>

          <div className="space-y-2 text-sm">
            <div className="flex justify-between">
              <span className="text-gray-500">Subtotal</span>
              <span>₹{order.subtotal.toLocaleString()}</span>
            </div>

            <div className="flex justify-between">
              <span className="text-gray-500">GST</span>
              <span>₹{order.gstAmount.toLocaleString()}</span>
            </div>

            <div className="flex justify-between border-t border-gray-100 pt-2 mt-2">
              <span className="font-semibold">Total</span>
              <span className="font-bold text-lg">
                ₹{order.totalAmount.toLocaleString()}
              </span>
            </div>

            {order.invoice && (
              <div className="flex justify-between pt-2">
                <span className="text-gray-500">Payment</span>

                <span
                  className={
                    order.invoice.paymentStatus === 'PAID'
                      ? 'text-green-600 font-medium'
                      : 'text-amber-600 font-medium'
                  }
                >
                  {order.invoice.paymentStatus} · {order.invoice.paymentTerms}
                </span>
              </div>
            )}
            {order.invoice && (
              <div className="space-y-3 border-t pt-3">
                <div className="flex justify-between text-sm">
                  <span className="text-gray-500">Amount paid</span>
                  <span>₹{(order.invoice.amountPaid ?? 0).toLocaleString()}</span>
                </div>
                <div className="flex justify-between text-sm">
                  <span className="text-gray-500">Balance due</span>
                  <span className="font-semibold">₹{(order.invoice.balanceDue ?? order.totalAmount).toLocaleString()}</span>
                </div>
                <button onClick={downloadInvoice} className="btn-secondary flex items-center gap-2">
                  <Download className="w-4 h-4" /> Download GST Invoice PDF
                </button>
                {isDistributor && order.invoice.paymentStatus !== 'PAID' && (
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                    <input
                      type="number"
                      min="0.01"
                      step="0.01"
                      max={order.invoice.balanceDue ?? order.totalAmount}
                      value={paymentAmount}
                      onChange={e => setPaymentAmount(e.target.value)}
                      placeholder="Payment received (₹)"
                      className="input"
                    />
                    <select className="input" value={paymentMethod} onChange={e => setPaymentMethod(e.target.value)}>
                      <option value="UPI">UPI</option>
                      <option value="BANK_TRANSFER">Bank transfer</option>
                      <option value="CASH">Cash</option>
                      <option value="CHEQUE">Cheque</option>
                      <option value="OTHER">Other</option>
                    </select>
                    <input className="input" value={paymentReference} onChange={e => setPaymentReference(e.target.value)} placeholder="Transaction / receipt reference (optional)" />
                    <input className="input" value={paymentNotes} onChange={e => setPaymentNotes(e.target.value)} placeholder="Payment notes (optional)" />
                    <button
                      onClick={() => paymentMutation.mutate()}
                      disabled={paymentMutation.isPending || !paymentAmount}
                      className="btn-primary sm:col-span-2"
                    >
                      {paymentMutation.isPending ? 'Saving...' : 'Record Payment'}
                    </button>
                  </div>
                )}
                {(order.invoice.paymentHistory?.length ?? 0) > 0 && (
                  <div className="border-t pt-3">
                    <h4 className="text-sm font-semibold mb-2">Payment receipt history</h4>
                    <div className="space-y-2">
                      {order.invoice.paymentHistory?.slice().reverse().map((payment, index) => (
                        <div key={payment.recordedAt + index} className="rounded-lg bg-gray-50 p-3 text-sm flex flex-wrap justify-between gap-2">
                          <div>
                            <p className="font-medium">{payment.paymentMethod.replace('_', ' ')} · {payment.recordedAt ? format(new Date(payment.recordedAt), 'dd MMM yyyy, hh:mm a') : 'Date unavailable'}</p>
                            {payment.referenceNumber && <p className="text-xs text-gray-500">Reference: {payment.referenceNumber}</p>}
                            {payment.notes && <p className="text-xs text-gray-500">{payment.notes}</p>}
                          </div>
                          <p className="font-semibold text-green-700">₹{payment.amount.toLocaleString()}</p>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            )}
          </div>
        </div>
      </div>

      {/* Order items */}
      <div className="card">
        <h3 className="font-semibold text-gray-900 mb-4 flex items-center gap-2">
          <Package className="w-4 h-4" />
          Order Items ({order.items.length})
        </h3>

        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead>
              <tr className="text-left text-xs text-gray-500 border-b border-gray-100">
                <th className="pb-3 font-medium">Product</th>
                <th className="pb-3 font-medium">SKU</th>
                <th className="pb-3 font-medium text-center">Qty</th>
                <th className="pb-3 font-medium text-right">Unit Price</th>
                <th className="pb-3 font-medium text-right">GST</th>
                <th className="pb-3 font-medium text-right">Line Total</th>
              </tr>
            </thead>

            <tbody className="divide-y divide-gray-50">
              {order.items.map((item, i) => (
                <tr key={i}>
                  <td className="py-3 font-medium text-gray-900">
                    {item.productName}
                  </td>

                  <td className="py-3 font-mono text-xs text-gray-500">
                    {item.productSku}
                  </td>

                  <td className="py-3 text-center text-gray-700">
                    {item.quantity}
                  </td>

                  <td className="py-3 text-right text-gray-700">
                    ₹{item.unitPrice}
                  </td>

                  <td className="py-3 text-right text-gray-500">
                    {item.gstRate}%
                  </td>

                  <td className="py-3 text-right font-semibold text-gray-900">
                    ₹{item.lineTotal}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}