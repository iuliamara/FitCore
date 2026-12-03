import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  root: "frontend",
  // FitCore has no client environment-variable contract. Keep private local
  // backend .env files and inherited VITE_* values out of all frontend builds.
  envDir: false,
  envPrefix: [],
  // Match endpoint paths, without intercepting the existing /api.js frontend module.
  server: { proxy: { '^/api(?:/|$)': 'http://127.0.0.1:8081' } },
  preview: { proxy: { '^/api(?:/|$)': 'http://127.0.0.1:8081' } },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.{js,jsx}'],
    setupFiles: ['./src/test/setup.js'],
    clearMocks: true,
    restoreMocks: true,
  },
})
