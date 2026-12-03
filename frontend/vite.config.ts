import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

const proxy = { '/api': 'http://localhost:8080' };

export default defineConfig({
  plugins: [react()],
  // En local la API se ve en la misma dirección que la página: no hace falta CORS.
  server: { proxy },
  preview: { proxy },
  test: { environment: 'jsdom' },
});
