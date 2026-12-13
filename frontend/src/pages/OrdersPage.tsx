import { useState, useRef, type MouseEvent } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'
import { ShoppingCart, Plus, X, Trash2, Upload, Download } from 'lucide-react'
import { ordersApi } from '../api/orders'
import { productsApi } from '../api/products'
import { useAuthStore } from '../store/authStore'
import { statusBadge, statusLabel } from '../utils/orderStatus'
import { formatDistanceToNow } from 'date-fns'
import type { Product } from '../types'

export default function OrdersPage() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const user = useAuthStore(s => s.user)

  const [page, setPage] = useState(0)
  const [showForm, setShowForm] = useState(false)
  const [shippingAddress, setShippingAddress] = useState('')
  const [notes, setNotes] = useState('')
  const [prescriptionFile, setPrescriptionFile] = useState<File | null>(null)
  const [createdOrderId, setCreatedOrderId] = useState<string | null>(null)

  const createdOrderIdRef = useRef<string | null>(null)

  const [uploadProgress, setUploadProgress] = useState(0)
  const [uploadStatus, setUploadStatus] = useState<
    'idle' | 'uploading' | 'uploaded' | 'failed'
  >('idle')

  const [selectedProducts, setSelectedProducts] = useState<
    Array<{ product: Product; quantity: number }>
  >([])

  const [error, setError] = useState('')

  const isDistributor =
    user?.role === 'DISTRIBUTOR' || user?.role === 'ADMIN'

  const { data, isLoading } = useQuery({
    queryKey: ['orders', isDistributor ? 'incoming' : 'my', page],
    queryFn: () =>
      isDistributor
        ? ordersApi.getIncoming(page)
        : ordersApi.getMyOrders(page),
  })

  const { data: productsData } = useQuery({
    queryKey: ['products', 'new-order'],
    queryFn: () => productsApi.list({ page: 0, size: 100 }),
    enabled: showForm,
  })

  // Create order and upload prescription
  const createOrder = useMutation({
    mutationFn: async () => {
      let orderId = createdOrderIdRef.current

      // Retry: order already exists, upload only
      if (!orderId) {
        if (!selectedProducts.length) {
          throw new Error('Please select at least one product')
        }

        if (!shippingAddress.trim()) {
          throw new Error('Shipping address is required')
        }

        const distributorIds = [
          ...new Set(
            selectedProducts.map(item => item.product.distributorId)
          ),
        ]

        if (distributorIds.length !== 1) {
          throw new Error(
            'Please select products from only one distributor'
          )
        }

        const order = await ordersApi.create({
          distributorOrgId: distributorIds[0],
          shippingAddress,
          notes,
          items: selectedProducts.map(item => ({
            productId: item.product.id,
            quantity: item.quantity,
          })),
        })

        orderId = order.id

        createdOrderIdRef.current = order.id
        setCreatedOrderId(order.id)
      }

      // Upload only if a file is selected
      if (prescriptionFile) {
        setUploadProgress(0)
        setUploadStatus('uploading')

        try {
          await ordersApi.uploadPrescription(
            orderId,
            prescriptionFile,
            percentage => setUploadProgress(percentage)
          )

          setUploadProgress(100)
          setUploadStatus('uploaded')
        } catch (uploadError) {
          setUploadStatus('failed')
          throw uploadError
        }
      }

      return orderId
    },

    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['orders'] })

      setShowForm(false)
      setSelectedProducts([])
      setShippingAddress('')
      setNotes('')
      setPrescriptionFile(null)
      setCreatedOrderId(null)
      createdOrderIdRef.current = null
      setUploadProgress(0)
      setUploadStatus('idle')
      setError('')
    },

    onError: (err: Error) => {
      if (createdOrderIdRef.current) {
        setError(
          'Order created, but prescription upload failed. You can select another file and retry.'
        )
      } else {
        setError(err.message || 'Failed to create order')
      }
    },
  })

  // Delete pending order
  const deleteOrder = useMutation({
    mutationFn: (orderId: string) =>
      ordersApi.deletePending(orderId),

    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['orders'] })
      window.alert('Pending order deleted successfully!')
    },

    onError: () => {
      window.alert('Failed to delete order. Please try again.')
    },
  })

  const handleDeleteOrder = (
    event: MouseEvent<HTMLButtonElement>,
    orderId: string,
    orderNumber: string
  ) => {
    event.stopPropagation()

    const confirmed = window.confirm(
      `Are you sure you want to delete order ${orderNumber}? This action cannot be undone.`
    )

    if (confirmed) {
      deleteOrder.mutate(orderId)
    }
  }

  const addProduct = (product: Product) => {
    setSelectedProducts(current => {
      const existing = current.find(
        item => item.product.id === product.id
      )

      if (existing) {
        return current.map(item =>
          item.product.id === product.id
            ? { ...item, quantity: item.quantity + 1 }
            : item
        )
      }

      return [...current, { product, quantity: 1 }]
    })
  }

  const updateQuantity = (productId: string, quantity: number) => {
    setSelectedProducts(current =>
      current.map(item =>
        item.product.id === productId
          ? { ...item, quantity: Math.max(1, quantity) }
          : item
      )
    )
  }

  const removeProduct = (productId: string) => {
    setSelectedProducts(current =>
      current.filter(item => item.product.id !== productId)
    )
  }

  const handlePrescriptionChange = (
    event: React.ChangeEvent<HTMLInputElement>
  ) => {
    const file = event.target.files?.[0]

    if (!file) {
      setPrescriptionFile(null)
      return
    }

    const allowedTypes = [
      'application/pdf',
      'image/jpeg',
      'image/png',
    ]

    if (!allowedTypes.includes(file.type)) {
      setError('Only PDF, JPG and PNG files are allowed')
      event.target.value = ''
      setPrescriptionFile(null)
      return
    }

    if (file.size > 10 * 1024 * 1024) {
      setError('Prescription must be less than 10 MB')
      event.target.value = ''
      setPrescriptionFile(null)
      return
    }

    setError('')
    setPrescriptionFile(file)
    setUploadProgress(0)
    setUploadStatus('idle')
  }

  const exportOrdersCsv = () => {
    const rows = data?.content ?? []
    if (!rows.length) {
      window.alert('There are no orders on this page to export.')
      return
    }
    const columns = ['Order Number', 'Buyer Organization', 'Distributor Organization', 'Status', 'Subtotal', 'GST', 'Total', 'Payment Status', 'Amount Paid', 'Balance Due', 'Tracking Number', 'Created At']
    const escapeCsv = (value: unknown) => {
      const text = value == null ? '' : String(value)
      return '"' + text.replace(/"/g, '""') + '"'
    }
    const lines = [
      columns.map(escapeCsv).join(','),
      ...rows.map(order => [
        order.orderNumber, order.buyerOrgName ?? order.buyerOrgId,
        order.distributorOrgName ?? order.distributorOrgId, order.status,
        order.subtotal, order.gstAmount, order.totalAmount,
        order.invoice?.paymentStatus, order.invoice?.amountPaid,
        order.invoice?.balanceDue, order.trackingNumber, order.createdAt
      ].map(escapeCsv).join(','))
    ]
    const blob = new Blob(['\\uFEFF' + lines.join('\\r\\n')], { type: 'text/csv;charset=utf-8;' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = 'medfarma-orders-page-' + (page + 1) + '.csv'
    document.body.appendChild(link)
    link.click()
    link.remove()
    URL.revokeObjectURL(url)
  }

  const formatFileSize = (bytes: number) => {
    if (bytes < 1024) return `${bytes} B`
    if (bytes < 1024 * 1024) {
      return `${(bytes / 1024).toFixed(1)} KB`
    }
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
  }

  return (
    <div className="space-y-6">

      {/* Page Header */}
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold text-gray-900">
            {isDistributor ? 'Incoming Orders' : 'My Orders'}
          </h1>

          <p className="text-gray-500 text-sm mt-1">
            {data?.totalElements ?? 0} total orders
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            onClick={exportOrdersCsv}
            disabled={!data?.content?.length}
            className="btn-secondary flex items-center gap-2 disabled:opacity-40"
            title="Export orders visible on this page to CSV"
          >
            <Download className="w-4 h-4" />
            Export CSV
          </button>
          {user?.role === 'HOSPITAL' && (
            <button
              onClick={() => {
                setError('')
                setShowForm(true)
              }}
              className="btn-primary flex items-center gap-2"
            >
              <Plus className="w-4 h-4" />
              New Order
            </button>
          )}
        </div>
      </div>

      {/* Create Order Form */}
      {showForm && (
        <div className="card space-y-5">

          <div className="flex items-center justify-between">
            <h2 className="text-lg font-semibold">
              {createdOrderId ? 'Complete Order Prescription' : 'Create New Order'}
            </h2>

            <button
              onClick={() => {
                if (!createdOrderIdRef.current) {
                  setShowForm(false)
                  setError('')
                }
              }}
              disabled={createOrder.isPending || !!createdOrderId}
              title={
                createdOrderId
                  ? 'Complete or retry prescription upload first'
                  : 'Close form'
              }
            >
              <X className="w-5 h-5" />
            </button>
          </div>

          {/* Products */}
          {!createdOrderId && (
            <div>
              <label className="block text-sm font-medium mb-2">
                Select Products
              </label>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                {productsData?.content?.map(product => (
                  <div
                    key={product.id}
                    className="border rounded-lg p-3 flex items-center justify-between"
                  >
                    <div>
                      <p className="font-medium text-sm">
                        {product.name}
                      </p>

                      <p className="text-xs text-gray-500">
                        {product.manufacturer}
                      </p>

                      <p className="text-sm font-semibold mt-1">
                        ₹{product.wholesalePrice}
                      </p>
                    </div>

                    <button
                      onClick={() => addProduct(product)}
                      className="btn-secondary text-xs"
                    >
                      Add
                    </button>
                  </div>
                ))}
              </div>

              {productsData?.content?.length === 0 && (
                <p className="text-sm text-red-600 mt-2">
                  No active products are available. Products must be added first.
                </p>
              )}
            </div>
          )}

          {/* Selected Products */}
          {!createdOrderId && selectedProducts.length > 0 && (
            <div>
              <h3 className="font-medium mb-2">
                Selected Products
              </h3>

              {selectedProducts.map(item => (
                <div
                  key={item.product.id}
                  className="flex items-center gap-3 border-b py-3"
                >
                  <div className="flex-1">
                    <p className="text-sm font-medium">
                      {item.product.name}
                    </p>

                    <p className="text-xs text-gray-500">
                      ₹{item.product.wholesalePrice}
                    </p>
                  </div>

                  <input
                    type="number"
                    min="1"
                    value={item.quantity}
                    onChange={e =>
                      updateQuantity(
                        item.product.id,
                        Number(e.target.value)
                      )
                    }
                    className="form-input w-20"
                  />

                  <button
                    onClick={() => removeProduct(item.product.id)}
                    className="text-red-600 text-sm"
                  >
                    Remove
                  </button>
                </div>
              ))}
            </div>
          )}

          {/* Shipping Address */}
          {!createdOrderId && (
            <div>
              <label className="block text-sm font-medium mb-2">
                Shipping Address
              </label>

              <textarea
                value={shippingAddress}
                onChange={e => setShippingAddress(e.target.value)}
                className="form-input"
                rows={3}
                placeholder="Enter complete shipping address"
              />
            </div>
          )}

          {/* Notes */}
          {!createdOrderId && (
            <div>
              <label className="block text-sm font-medium mb-2">
                Notes (Optional)
              </label>

              <textarea
                value={notes}
                onChange={e => setNotes(e.target.value)}
                className="form-input"
                rows={2}
                placeholder="Additional instructions"
              />
            </div>
          )}

          {/* Prescription Upload */}
          <div>
            <label className="block text-sm font-medium mb-2">
              Upload Prescription (Optional)
            </label>

            <div className="border border-dashed rounded-lg p-4">
              <input
                type="file"
                accept=".pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png"
                onChange={handlePrescriptionChange}
                className="form-input"
                disabled={createOrder.isPending}
              />

              {prescriptionFile && (
                <p className="text-sm text-gray-700 mt-2 break-all">
                  <Upload className="w-4 h-4 inline mr-1" />
                  Selected: {prescriptionFile.name}
                </p>
              )}

              <p className="text-xs text-gray-500 mt-2">
                Accepted formats: PDF, JPG, PNG. Maximum size: 10 MB.
              </p>
            </div>
          </div>

          {/* Upload Progress */}
          {uploadStatus === 'uploading' && (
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

          {/* Upload Status */}
          {uploadStatus === 'uploaded' && (
            <p className="text-sm text-green-600 font-medium">
              ✓ Prescription uploaded successfully.
            </p>
          )}

          {uploadStatus === 'failed' && (
            <p className="text-sm text-red-600 font-medium">
              ✕ Prescription upload failed. Please retry.
            </p>
          )}

          {/* Error */}
          {error && (
            <p className="text-sm text-red-600">
              {error}
            </p>
          )}

          {/* Submit */}
          <button
            onClick={() => createOrder.mutate()}
            disabled={
              createOrder.isPending ||
              (!createdOrderId && selectedProducts.length === 0) ||
              (!!createdOrderId && !prescriptionFile)
            }
            className="btn-primary disabled:opacity-50"
          >
            {createOrder.isPending
              ? createdOrderId
                ? `Uploading... ${uploadProgress}%`
                : 'Creating Order...'
              : createdOrderId
                ? 'Retry Prescription Upload'
                : 'Submit Order'}
          </button>

          {!createdOrderId && (
            <p className="text-xs text-gray-500">
              You can submit an order without a prescription if it is not required.
            </p>
          )}
        </div>
      )}

      {/* Orders List */}
      {isLoading ? (
        <div className="card animate-pulse space-y-4">
          {[...Array(5)].map((_, i) => (
            <div
              key={i}
              className="h-16 bg-gray-100 rounded"
            />
          ))}
        </div>
      ) : (
        <>
          <div className="card p-0 overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="bg-gray-50 border-b border-gray-100">
                <tr>
                  <th className="text-left px-6 py-3 text-xs font-medium text-gray-500">
                    Order #
                  </th>

                  <th className="text-left px-4 py-3 text-xs font-medium text-gray-500">
                    {isDistributor ? 'Hospital' : 'Distributor'}
                  </th>

                  <th className="text-left px-4 py-3 text-xs font-medium text-gray-500">
                    Items
                  </th>

                  <th className="text-left px-4 py-3 text-xs font-medium text-gray-500">
                    Amount
                  </th>

                  <th className="text-left px-4 py-3 text-xs font-medium text-gray-500">
                    Status
                  </th>

                  <th className="text-left px-4 py-3 text-xs font-medium text-gray-500">
                    Prescription
                  </th>

                  <th className="text-left px-4 py-3 text-xs font-medium text-gray-500">
                    Created
                  </th>

                  <th className="px-4 py-3"></th>
                </tr>
              </thead>

              <tbody className="divide-y divide-gray-50">
                {data?.content?.map(order => (
                  <tr
                    key={order.id}
                    className="hover:bg-gray-50 cursor-pointer"
                    onClick={() => navigate(`/orders/${order.id}`)}
                  >
                    <td className="px-6 py-4 font-medium text-blue-600">
                      {order.orderNumber}
                    </td>

                    <td className="px-4 py-4 text-gray-700">
                      {isDistributor
                        ? (order.buyerOrgName ?? order.buyerOrgId)
                        : (order.distributorOrgName ?? order.distributorOrgId)}
                    </td>

                    <td className="px-4 py-4 text-gray-600">
                      {order.items.length}
                    </td>

                    <td className="px-4 py-4 font-semibold">
                      ₹{order.totalAmount.toLocaleString()}
                    </td>

                    <td className="px-4 py-4">
                      <span className={statusBadge[order.status]}>
                        {statusLabel[order.status]}
                      </span>
                    </td>

                    <td className="px-4 py-4">
                      {order.prescription?.fileName ? (
                        <div>
                          <p
                            className="text-green-600 text-xs font-medium max-w-40 truncate"
                            title={order.prescription.fileName}
                          >
                            ✓ {order.prescription.fileName}
                          </p>

                          <p className="text-xs text-gray-400 mt-1">
                            {formatFileSize(order.prescription.fileSize)}
                          </p>
                        </div>
                      ) : (
                        <span className="text-xs text-gray-400">
                          Not uploaded
                        </span>
                      )}
                    </td>

                    <td className="px-4 py-4 text-gray-500 text-xs">
                      {formatDistanceToNow(new Date(order.createdAt), {
                        addSuffix: true,
                      })}
                    </td>

                    <td className="px-4 py-4">
                      <div className="flex items-center gap-3">
                        <button
                          onClick={event => {
                            event.stopPropagation()
                            navigate(`/orders/${order.id}`)
                          }}
                          className="text-blue-600 text-xs hover:underline"
                        >
                          View
                        </button>

                        {user?.role === 'HOSPITAL' &&
                          order.status === 'PENDING' && (
                            <button
                              onClick={event =>
                                handleDeleteOrder(
                                  event,
                                  order.id,
                                  order.orderNumber
                                )
                              }
                              disabled={deleteOrder.isPending}
                              className="text-red-600 hover:text-red-800 disabled:opacity-40 flex items-center gap-1 text-xs"
                            >
                              <Trash2 className="w-4 h-4" />

                              {deleteOrder.isPending &&
                              deleteOrder.variables === order.id
                                ? 'Deleting...'
                                : 'Delete'}
                            </button>
                          )}
                      </div>
                    </td>
                  </tr>
                ))}

                {data?.content?.length === 0 && (
                  <tr>
                    <td
                      colSpan={8}
                      className="px-6 py-12 text-center"
                    >
                      <ShoppingCart className="w-10 h-10 text-gray-300 mx-auto mb-2" />
                      <p className="text-gray-500">
                        No orders found
                      </p>
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>

          {/* Pagination */}
          {data && data.totalPages > 1 && (
            <div className="flex items-center justify-center gap-2">
              <button
                onClick={() => setPage(p => Math.max(0, p - 1))}
                disabled={data.first}
                className="btn-secondary text-sm disabled:opacity-40"
              >
                Previous
              </button>

              <span className="text-sm text-gray-600">
                Page {data.number + 1} of {data.totalPages}
              </span>

              <button
                onClick={() => setPage(p => p + 1)}
                disabled={data.last}
                className="btn-secondary text-sm disabled:opacity-40"
              >
                Next
              </button>
            </div>
          )}
        </>
      )}
    </div>
  )
}