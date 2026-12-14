import { userApi } from './axios'

export interface DriverUser {
  id: string
  email: string
  firstName: string
  lastName: string
  phone?: string
  role: 'DRIVER'
  organizationId: string
  active: boolean
  mustChangePassword?: boolean
}

export const driversApi = {
  list: (organizationId?: string) =>
    userApi.get<DriverUser[]>('/drivers', { params: organizationId ? { organizationId } : {} }).then(r => r.data),
  create: (data: { firstName: string; lastName: string; email: string; password: string; phone?: string; organizationId?: string }) =>
    userApi.post<DriverUser>('/drivers', data).then(r => r.data),
  setActive: (id: string, active: boolean) =>
    userApi.patch<DriverUser>(`/drivers/${id}/active`, null, { params: { active } }).then(r => r.data),
}
