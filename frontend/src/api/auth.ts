import { userApi } from './axios'
import type { AuthResponse } from '../types'

export const authApi = {
  login: (email: string, password: string) =>
    userApi.post<AuthResponse>('/auth/login', { email, password }).then(r => r.data),

  sendVerificationOtp: (email: string) => userApi.post('/auth/email/verification-otp', { email }).then(r => r.data),
  verifyEmail: (email: string, otp: string) => userApi.post('/auth/email/verify', { email, otp }).then(r => r.data),
  forgotPassword: (email: string) => userApi.post('/auth/password/forgot', { email }).then(r => r.data),
  resetPassword: (email: string, otp: string, newPassword: string) => userApi.post('/auth/password/reset', { email, otp, newPassword }).then(r => r.data),
  getOrganizationProfile: () => userApi.get('/organizations/me').then(r => r.data),
  updateOrganizationProfile: (data: unknown) => userApi.put('/organizations/me', data).then(r => r.data),
  changePassword: (currentPassword: string, newPassword: string) => userApi.patch('/users/me/password', { currentPassword, newPassword }),
  register: (data: {
    firstName: string
    lastName: string
    email: string
    password: string
    phone?: string
    role: string
    organizationId: string
  }) => userApi.post<AuthResponse>('/auth/register', data).then(r => r.data),
}
