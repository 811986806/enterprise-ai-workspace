import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// 初始化本机开发端口和 Java 后端代理目标。
export default defineConfig({
  plugins: [react()],
  server: {
    host: '127.0.0.1',
    port: 5173,
    strictPort: true,
    proxy: { '/api': 'http://127.0.0.1:8081' },
  },
});