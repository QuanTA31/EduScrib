import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    // Same-origin API calls so the HttpOnly refresh cookie (SameSite=Strict) works in dev
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
