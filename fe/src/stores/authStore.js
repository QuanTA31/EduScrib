import { create } from 'zustand'

// Access token lives in memory only; the refresh token is an HttpOnly cookie set by the API.
export const useAuthStore = create((set) => ({
  accessToken: null,
  user: null,
  initialized: false,
  setSession: ({ accessToken, user }) => set({ accessToken, user, initialized: true }),
  setUser: (user) => set({ user }),
  clear: () => set({ accessToken: null, user: null, initialized: true }),
}))

export const HOME_BY_ROLE = {
  TEACHER: '/app',
  STUDENT: '/learn',
  ADMIN: '/admin',
}

/** True when the admin must set up 2FA before using the admin area (the API blocks everything else until then). */
export const needsTwoFactorSetup = (user) => user.role === 'ADMIN' && user.twoFactorMandatory && !user.twoFactorEnabled

/** Where a freshly signed-in user lands (forced steps first: password change, display name, admin 2FA setup). */
export const homeFor = (user) =>
  user.mustChangePassword
    ? '/change-password'
    : user.needsDisplayName
      ? '/welcome'
      : needsTwoFactorSetup(user)
        ? '/admin/security'
        : HOME_BY_ROLE[user.role]
