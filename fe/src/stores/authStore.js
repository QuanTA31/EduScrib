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

/** Where a freshly signed-in user lands (forced steps first). */
export const homeFor = (user) =>
  user.mustChangePassword ? '/change-password' : user.needsDisplayName ? '/welcome' : HOME_BY_ROLE[user.role]
