import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    // The API allows this exact origin in its CORS settings, so the port must not drift.
    port: 5173,
    strictPort: true,
  },
});
