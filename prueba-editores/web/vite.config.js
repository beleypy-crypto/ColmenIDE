import { defineConfig } from "vite";
import { fileURLToPath } from "node:url";

const aqui = (archivo) => fileURLToPath(new URL(archivo, import.meta.url));

export default defineConfig({
  base: "./",
  build: {
    outDir: aqui("../src/main/assets/web"),
    emptyOutDir: true,
    target: "es2020",
    chunkSizeWarningLimit: 6000,
    rollupOptions: {
      input: {
        codemirror: aqui("codemirror.html"),
        monaco: aqui("monaco.html"),
      },
    },
  },
});
