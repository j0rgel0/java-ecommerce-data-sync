import { defineConfig } from 'vite'

export default defineConfig({
  server: {
    fs: { allow: ['.', '../examples'] },
    proxy: { '/api': process.env.API_ORIGIN || 'http://127.0.0.1:8080' },
  },
  test: { maxWorkers: 1, testTimeout: 10000 },
})
