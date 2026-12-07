import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { env } from 'node:process'

// Match endpoint paths, without intercepting the existing /api.js frontend module.
const apiProxy = { '^/api(?:/|$)': env.FITCORE_API_PROXY_TARGET || 'http://127.0.0.1:8081' }

export default defineConfig({
  plugins: [react()],
  root: "frontend",
  server: {
    proxy: apiProxy,
    watch: env.FITCORE_VITE_USE_POLLING === 'true' ? { usePolling: true } : undefined,
  },
  preview: { proxy: apiProxy },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.{js,jsx}'],
    setupFiles: ['./src/test/setup.js'],
    clearMocks: true,
    restoreMocks: true,
  },
})
