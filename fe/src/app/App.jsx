import { useEffect } from 'react'
import { MotionConfig } from 'motion/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { RouterProvider } from 'react-router'
import { Toaster } from 'sonner'
import { router } from './router.jsx'
import { refreshSession } from '../lib/api.js'
import { useAuthStore } from '../stores/authStore.js'

const queryClient = new QueryClient({
  defaultOptions: {
    queries: { retry: 1, refetchOnWindowFocus: false, staleTime: 30_000 },
  },
})

// Restores the session from the HttpOnly refresh cookie on page load
function useSessionBootstrap() {
  useEffect(() => {
    refreshSession().catch(() => useAuthStore.getState().clear())
  }, [])
}

export default function App() {
  useSessionBootstrap()
  return (
    <QueryClientProvider client={queryClient}>
      <MotionConfig reducedMotion="user">
        <RouterProvider router={router} />
        <Toaster position="top-right" richColors closeButton />
      </MotionConfig>
    </QueryClientProvider>
  )
}
