import { orderApi } from './axios'
import type { Order, PageResponse } from '../types'

export interface DeliveryLocationPoint {
  id: string
  orderId: string
  orderNumber: string
  latitude: number
  longitude: number
  accuracyMeters?: number
  speedMetersPerSecond?: number
  headingDegrees?: number
  recordedAt: string
  receivedAt: string
}

export const ordersApi = {
  getTracking: (orderId: string) =>
    orderApi.get<DeliveryLocationPoint[]>(`/orders/${orderId}/tracking`).then(r => r.data),

  updateTrackingLocation: (orderId: string, location: {
    latitude: number
    longitude: number
    accuracyMeters?: number
    speedMetersPerSecond?: number
    headingDegrees?: number
    recordedAt: string
  }) =>
    orderApi.post<DeliveryLocationPoint>(`/orders/${orderId}/tracking/locations`, location).then(r => r.data),

  recordPayment: (id: string, payment: { amount: number; paymentMethod: string; referenceNumber?: string; notes?: string }) =>
    orderApi.patch<Order>(`/orders/${id}/payments`, payment).then(r => r.data),

  downloadInvoice: (id: string) =>
    orderApi.get(`/orders/${id}/invoice/pdf`, { responseType: 'blob' }).then(r => r.data),

  create: (data: {
    distributorOrgId: string
    shippingAddress: string
    notes?: string
    items: Array<{ productId: string; quantity: number }>
  }) => orderApi.post<Order>('/orders', data).then(r => r.data),

  // Upload prescription with progress tracking
  uploadPrescription: (
    orderId: string,
    file: File,
    onProgress?: (percentage: number) => void
  ) => {
    const formData = new FormData()
    formData.append('file', file)

    return orderApi.post(
      `/orders/${orderId}/prescription`,
      formData,
      {
        onUploadProgress: (event) => {
          if (event.total) {
            const percentage = Math.round(
              (event.loaded * 100) / event.total
            )
            onProgress?.(percentage)
          }
        },
      }
    ).then(r => r.data)
  },

  // View or download prescription
  getPrescription: (orderId: string) =>
    orderApi.get(`/orders/${orderId}/prescription`, {
      responseType: 'blob',
    }).then(r => r.data),

  getById: (id: string) =>
    orderApi.get<Order>(`/orders/${id}`).then(r => r.data),

  getMyOrders: (page = 0, size = 100) =>
    orderApi.get<PageResponse<Order>>('/orders/my', {
      params: { page, size },
    }).then(r => r.data),

  getIncoming: (page = 0, size = 100) =>
    orderApi.get<PageResponse<Order>>('/orders/incoming', {
      params: { page, size },
    }).then(r => r.data),

  getAssignedDriverOrders: (page = 0) =>
    orderApi.get<PageResponse<Order>>('/driver/orders', { params: { page, size: 50 } }).then(r => r.data),

  getAvailableDriverOrders: (page = 0) =>
    orderApi.get<PageResponse<Order>>('/driver/available', { params: { page, size: 50 } }).then(r => r.data),

  claimDelivery: (id: string) =>
    orderApi.post<Order>(`/orders/${id}/driver/claim`).then(r => r.data),

  approve: (id: string) =>
    orderApi.patch<Order>(`/orders/${id}/approve`).then(r => r.data),

  reject: (id: string, reason: string) =>
    orderApi.patch<Order>(`/orders/${id}/reject`, { reason }).then(r => r.data),

  dispatch: (id: string, trackingNumber: string) =>
    orderApi.patch<Order>(`/orders/${id}/dispatch`, {
      trackingNumber,
    }).then(r => r.data),

  confirmDelivery: (id: string) =>
    orderApi.patch<Order>(`/orders/${id}/deliver`).then(r => r.data),

  cancel: (id: string) =>
    orderApi.patch<Order>(`/orders/${id}/cancel`).then(r => r.data),

  deletePending: (id: string) =>
    orderApi.delete(`/orders/${id}`),
}