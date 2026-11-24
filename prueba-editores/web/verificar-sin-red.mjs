// Falla si los archivos generados cargan algo desde internet.
// Busca cargas reales (src/href en HTML, url() en CSS, import/fetch/Worker en
// JS) hacia http(s):// que no sea el dominio local de WebViewAssetLoader.
// Las URLs que solo aparecen en textos o comentarios no se cargan nunca.
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join, extname } from "node:path";
import { fileURLToPath } from "node:url";

const RAIZ = fileURLToPath(new URL("../src/main/assets/web", import.meta.url));
const PERMITIDO = /^https?:\/\/appassets\.androidplatform\.net\//;
const PATRONES = {
  ".html": [/\b(?:src|href)\s*=\s*["'](https?:\/\/[^"']+)/g],
  ".css": [/url\(\s*["']?(https?:\/\/[^"')]+)/g],
  ".js": [
    /\bimport\s*\(\s*["'`](https?:\/\/[^"'`]+)/g,
    /\bfrom\s*["'](https?:\/\/[^"']+)/g,
    /\bfetch\s*\(\s*["'`](https?:\/\/[^"'`]+)/g,
    /\bnew\s+(?:Shared)?Worker\s*\(\s*["'`](https?:\/\/[^"'`]+)/g,
    /\bimportScripts\s*\(\s*["'`](https?:\/\/[^"'`]+)/g,
  ],
};

function archivos(dir) {
  return readdirSync(dir).flatMap((nombre) => {
    const ruta = join(dir, nombre);
    return statSync(ruta).isDirectory() ? archivos(ruta) : [ruta];
  });
}

const problemas = [];
for (const ruta of archivos(RAIZ)) {
  const patrones = PATRONES[extname(ruta)];
  if (!patrones) continue;
  const contenido = readFileSync(ruta, "utf8");
  for (const patron of patrones) {
    for (const coincidencia of contenido.matchAll(patron)) {
      if (!PERMITIDO.test(coincidencia[1])) problemas.push(`${ruta}: ${coincidencia[1]}`);
    }
  }
}

if (problemas.length > 0) {
  console.error("Se encontraron cargas externas:\n" + problemas.join("\n"));
  process.exit(1);
}
console.log("Sin cargas externas en assets/web.");
