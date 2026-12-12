import { useQuery } from '@tanstack/react-query'
import {
  Package,
  ShoppingCart,
  AlertTriangle,
  Clock,
  RefreshCw,
  TrendingUp,
  Activity,
} from 'lucide-react'
import { formatDistanceToNow, format, isValid } from 'date-fns'

import StatCard from '../../../components/common/StatCard'
import { productsApi } from '../../../api/products'
import { ordersApi } from '../../../api/orders'
import { statusBadge, statusLabel } from '../../../utils/orderStatus'

const formatCurrency = (amount: number) =>
  new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency: 'INR',
    maximumFractionDigits: 0,
  }).format(amount ?? 0)

const formatDate = (date?: string) => {
  if (!date) return 'Date unavailable'

  const parsedDate = new Date(date)

  return isValid(parsedDate)
    ? format(parsedDate, 'dd MMM yyyy')
    : 'Date unavailable'
}

export default function AdminDashboard() {
  const {
    data: products,
    isLoading: productsLoading,
    isError: productsError,
    refetch: refetchProducts,
  } = useQuery({
    queryKey: ['products', 'admin-count'],
    queryFn: () => productsApi.list({ page: 0, size: 1 }),
  })

  const {
    data: lowStock,
    isLoading: lowStockLoading,
    isError: lowStockError,
    refetch: refetchLowStock,
  } = useQuery({
    queryKey: ['inventory', 'low-stock'],
    queryFn: productsApi.getLowStock,
  })

  const {
    data: expiring,
    isLoading: expiringLoading,
    isError: expiringError,
    refetch: refetchExpiring,
  } = useQuery({
    queryKey: ['inventory', 'expiring'],
    queryFn: () => productsApi.getExpiring(30),
  })

  const {
    data: recentOrders,
    isLoading: ordersLoading,
    isError: ordersError,
    refetch: refetchOrders,
  } = useQuery({
    queryKey: ['orders', 'incoming'],
    queryFn: () => ordersApi.getIncoming(0),
  })

  const isLoading =
    productsLoading ||
    lowStockLoading ||
    expiringLoading ||
    ordersLoading

  const refreshDashboard = () => {
    refetchProducts()
    refetchLowStock()
    refetchExpiring()
    refetchOrders()
  }

  const hasError =
    productsError ||
    lowStockError ||
    expiringError ||
    ordersError

  const lowStockItems = lowStock ?? []
  const expiringItems = expiring ?? []
  const orderItems = recentOrders?.content ?? []

  return (
    <div className="space-y-6">

      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-gray-900">
            Admin Dashboard
          </h1>
          <p className="text-gray-500 text-sm mt-1">
            MedFarma system overview and inventory monitoring
          </p>
        </div>

        <button
          onClick={refreshDashboard}
          disabled={isLoading}
          className="inline-flex items-center justify-center gap-2 px-4 py-2
                     rounded-lg bg-blue-600 text-white text-sm font-medium
                     hover:bg-blue-700 disabled:opacity-50 transition-colors"
        >
          <RefreshCw
            className={`w-4 h-4 ${isLoading ? 'animate-spin' : ''}`}
          />
          Refresh
        </button>
      </div>

      {/* API error message */}
      {hasError && (
        <div className="flex items-start gap-3 p-4 rounded-lg border border-red-200 bg-red-50">
          <AlertTriangle className="w-5 h-5 text-red-600 mt-0.5" />
          <div>
            <p className="text-sm font-semibold text-red-800">
              Some dashboard data could not be loaded.
            </p>
            <p className="text-sm text-red-700 mt-1">
              Check whether the backend services are running, then click Refresh.
            </p>
          </div>
        </div>
      )}

      {/* Statistics */}
      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-5">

        <StatCard
          title="Total Products"
          value={
            productsLoading
              ? '...'
              : productsError
                ? '—'
                : products?.totalElements ?? 0
          }
          icon={Package}
          color="blue"
          subtitle="Registered products"
        />

        <StatCard
          title="Low Stock Items"
          value={
            lowStockLoading
              ? '...'
              : lowStockError
                ? '—'
                : lowStockItems.length
          }
          icon={AlertTriangle}
          color="amber"
          subtitle="Requires restocking"
        />

        <StatCard
          title="Expiring Soon"
          value={
            expiringLoading
              ? '...'
              : expiringError
                ? '—'
                : expiringItems.length
          }
          icon={Clock}
          color="red"
          subtitle="Within next 30 days"
        />

        <StatCard
          title="Total Orders"
          value={
            ordersLoading
              ? '...'
              : ordersError
                ? '—'
                : recentOrders?.totalElements ?? 0
          }
          icon={ShoppingCart}
          color="green"
          subtitle="Orders received"
        />

      </div>

      {/* Inventory and Expiry */}
      <div className="grid grid-cols-1 xl:grid-cols-2 gap-6">

        {/* Low Stock */}
        <div className="card">
          <div className="flex items-center justify-between mb-4">
            <h3 className="font-semibold text-gray-900 flex items-center gap-2">
              <AlertTriangle className="w-5 h-5 text-amber-500" />
              Low Stock Alerts
            </h3>

            <span className="text-xs font-medium px-2 py-1 rounded-full bg-amber-100 text-amber-700">
              {lowStockItems.length} Items
            </span>
          </div>

          {lowStockLoading ? (
            <p className="text-sm text-gray-500 py-6 text-center">
              Loading stock information...
            </p>
          ) : lowStockError ? (
            <p className="text-sm text-red-600 py-6 text-center">
              Unable to load low-stock information.
            </p>
          ) : lowStockItems.length === 0 ? (
            <p className="text-sm text-gray-500 py-6 text-center">
              All stock levels are healthy.
            </p>
          ) : (
            <div className="space-y-3">
              {lowStockItems.slice(0, 8).map((item) => (
                <div
                  key={item.id}
                  className="flex items-center justify-between gap-3 py-3 border-b border-gray-100 last:border-0"
                >
                  <div className="min-w-0">
                    <p className="text-sm font-medium text-gray-900 truncate">
                      {item.productName}
                    </p>
                    <p className="text-xs text-gray-500 mt-1">
                      SKU: {item.productSku}
                    </p>
                    <p className="text-xs text-gray-400">
                      Warehouse: {item.warehouseId}
                    </p>
                  </div>

                  <div className="text-right shrink-0">
                    <p className="text-sm font-bold text-amber-600">
                      {item.quantityAvailable} units
                    </p>
                    <p className="text-xs text-gray-500">
                      Reorder at {item.reorderLevel}
                    </p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Expiring Products */}
        <div className="card">
          <div className="flex items-center justify-between mb-4">
            <h3 className="font-semibold text-gray-900 flex items-center gap-2">
              <Clock className="w-5 h-5 text-red-500" />
              Expiring Medicines
            </h3>

            <span className="text-xs font-medium px-2 py-1 rounded-full bg-red-100 text-red-700">
              Next 30 Days
            </span>
          </div>

          {expiringLoading ? (
            <p className="text-sm text-gray-500 py-6 text-center">
              Loading expiry information...
            </p>
          ) : expiringError ? (
            <p className="text-sm text-red-600 py-6 text-center">
              Unable to load expiry information.
            </p>
          ) : expiringItems.length === 0 ? (
            <p className="text-sm text-gray-500 py-6 text-center">
              No medicines expiring in the next 30 days.
            </p>
          ) : (
            <div className="space-y-3">
              {expiringItems.slice(0, 8).map((item) => (
                <div
                  key={item.id}
                  className="flex items-center justify-between gap-3 py-3 border-b border-gray-100 last:border-0"
                >
                  <div className="min-w-0">
                    <p className="text-sm font-medium text-gray-900 truncate">
                      {item.productName}
                    </p>
                    <p className="text-xs text-gray-500 mt-1">
                      Batch: {item.batchNumber}
                    </p>
                    <p className="text-xs text-gray-400">
                      {item.quantityAvailable} units available
                    </p>
                  </div>

                  <div className="text-right shrink-0">
                    <p className="text-sm font-semibold text-red-600">
                      {formatDate(item.expiryDate)}
                    </p>
                    <p className="text-xs text-gray-500">
                      Expiry date
                    </p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

      </div>

      {/* Recent Orders */}
      <div className="card">

        <div className="flex items-center justify-between mb-4">
          <h3 className="font-semibold text-gray-900 flex items-center gap-2">
            <ShoppingCart className="w-5 h-5 text-blue-500" />
            Recent Orders
          </h3>

          <span className="text-xs text-gray-500">
            Latest orders received
          </span>
        </div>

        {ordersLoading ? (
          <p className="text-sm text-gray-500 py-8 text-center">
            Loading recent orders...
          </p>
        ) : ordersError ? (
          <p className="text-sm text-red-600 py-8 text-center">
            Unable to load recent orders.
          </p>
        ) : orderItems.length === 0 ? (
          <div className="text-center py-8">
            <ShoppingCart className="w-10 h-10 text-gray-300 mx-auto mb-2" />
            <p className="text-sm text-gray-500">
              No orders available yet.
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left">
              <thead>
                <tr className="border-b border-gray-200">
                  <th className="py-3 px-3 text-xs font-semibold text-gray-500">
                    Order Number
                  </th>
                  <th className="py-3 px-3 text-xs font-semibold text-gray-500">
                    Buyer
                  </th>
                  <th className="py-3 px-3 text-xs font-semibold text-gray-500">
                    Date
                  </th>
                  <th className="py-3 px-3 text-xs font-semibold text-gray-500">
                    Amount
                  </th>
                  <th className="py-3 px-3 text-xs font-semibold text-gray-500">
                    Status
                  </th>
                </tr>
              </thead>

              <tbody>
                {orderItems.slice(0, 8).map((order) => (
                  <tr
                    key={order.id}
                    className="border-b border-gray-50 last:border-0 hover:bg-gray-50"
                  >
                    <td className="py-3 px-3 text-sm font-medium text-gray-900">
                      {order.orderNumber}
                    </td>

                    <td className="py-3 px-3 text-sm text-gray-600">
                      {order.buyerOrgName ?? order.buyerOrgId}
                    </td>

                    <td className="py-3 px-3 text-sm text-gray-500">
                      {order.createdAt
                        ? formatDistanceToNow(
                            new Date(order.createdAt),
                            { addSuffix: true }
                          )
                        : 'Unavailable'}
                    </td>

                    <td className="py-3 px-3 text-sm font-medium text-gray-900">
                      {formatCurrency(order.totalAmount)}
                    </td>

                    <td className="py-3 px-3">
                      <span
                        className={
                          statusBadge[order.status] ?? 'badge-gray'
                        }
                      >
                        {statusLabel[order.status] ?? order.status}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

      </div>

      {/* Footer */}
      <div className="flex items-center gap-2 text-xs text-gray-400">
        <Activity className="w-4 h-4" />
        MedFarma Admin Control Panel
        <span className="ml-auto flex items-center gap-1">
          <TrendingUp className="w-3 h-3" />
          Live API data
        </span>
      </div>

    </div>
  )
}
