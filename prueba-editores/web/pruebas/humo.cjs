// Prueba de humo de los editores web en Chromium sin pantalla.
// Uso: node pruebas/humo.cjs   (necesita playwright instalado globalmente)
const { chromium } = require("playwright");
const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");

const RAIZ = path.join(__dirname, "../../src/main/assets/web");
const TIPOS = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".ttf": "font/ttf" };
const pausa = (ms) => new Promise((r) => setTimeout(r, ms));

function servidor() {
  return http.createServer((req, res) => {
    const archivo = path.join(RAIZ, decodeURIComponent(req.url.split("?")[0]));
    if (!archivo.startsWith(RAIZ) || !fs.existsSync(archivo)) { res.writeHead(404).end(); return; }
    res.writeHead(200, { "content-type": TIPOS[path.extname(archivo)] || "application/octet-stream" });
    fs.createReadStream(archivo).pipe(res);
  });
}

const fallos = [];
function comprobar(nombre, condicion, detalle) {
  console.log(`${condicion ? "OK   " : "FALLO"} ${nombre}${condicion ? "" : " — " + detalle}`);
  if (!condicion) fallos.push(nombre);
}

(async () => {
  const srv = servidor().listen(0, "127.0.0.1");
  await new Promise((r) => srv.once("listening", r));
  const base = `http://127.0.0.1:${srv.address().port}`;
  const navegador = await chromium.launch();
  for (const editor of ["codemirror", "monaco"]) {
    const pagina = await navegador.newPage({ viewport: { width: 412, height: 800 } });
    const errores = [];
    pagina.on("pageerror", (e) => errores.push(String(e)));
    pagina.on("console", (m) => { if (m.type() === "error") errores.push(m.text()); });
    await pagina.goto(`${base}/${editor}.html`);
    await pagina.waitForFunction(() => window.editor !== undefined, null, { timeout: 15000 });
    const api = (fn, ...args) => pagina.evaluate(fn, ...args);

    // 1. Texto con caracteres especiales desde la barra de teclas.
    await api(() => editor.cargar("def suma(a, b):\n    return a + b\n", "python"));
    await pausa(300);
    await api(() => { editor.mover("abajo"); editor.mover("abajo"); editor.insertar('# ñandú 😀 \\ fin'); });
    comprobar(`${editor}: inserta tildes, emoji y barras`, (await api(() => editor.texto())).includes("# ñandú 😀 \\ fin"), await api(() => editor.texto()));

    // 2. Deshacer nunca borra el texto cargado.
    await api(() => editor.cargar("muestra cargada\n", "python"));
    await pausa(300);
    await api(() => editor.insertar("x"));
    await pausa(700);
    await api(() => { editor.deshacer(); editor.deshacer(); editor.deshacer(); });
    comprobar(`${editor}: deshacer no borra la muestra`, (await api(() => editor.texto())).includes("muestra cargada"), await api(() => editor.texto()));

    // 3. La barra de teclas escribe como el teclado: cierra y salta paréntesis.
    await api(() => editor.cargar("", "javascript"));
    await pausa(300);
    await api(() => editor.insertar("{"));
    comprobar(`${editor}: "{" de la barra cierra con "}"`, (await api(() => editor.texto())) === "{}", JSON.stringify(await api(() => editor.texto())));
    await api(() => editor.cargar("", "javascript"));
    await pausa(300);
    await api(() => { editor.insertar("f"); editor.insertar("("); editor.insertar(")"); });
    comprobar(`${editor}: "(" y ")" dan "()" sin duplicar`, (await api(() => editor.texto())) === "f()", JSON.stringify(await api(() => editor.texto())));

    // 4. Tab alinea al siguiente múltiplo de 4.
    await api(() => editor.cargar("", "python"));
    await pausa(300);
    await api(() => { editor.insertar("ab"); editor.tab(); });
    comprobar(`${editor}: Tab alinea a 4 columnas`, (await api(() => editor.texto())) === "ab  ", JSON.stringify(await api(() => editor.texto())));

    // 5. Funciones de editor completas (menú contextual y sugerencias).
    if (editor === "monaco") {
      await api(() => editor.cargar("print(1)\nprint(2)\n", "python"));
      await pausa(300);
      await pagina.mouse.click(200, 30, { button: "right" });
      const menu = await pagina.waitForSelector(".monaco-menu", { timeout: 3000 }).then(() => true, () => false);
      comprobar("monaco: menú contextual (copiar/pegar)", menu, "no apareció .monaco-menu");
      await pagina.keyboard.press("Escape");
      await pagina.mouse.click(200, 60);
      await pagina.keyboard.press("End");
      await pagina.keyboard.press("Enter");
      await pagina.keyboard.type("pri", { delay: 50 });
      const sugerencias = await pagina.waitForSelector(".suggest-widget.visible", { timeout: 3000 }).then(() => true, () => false);
      comprobar("monaco: sugerencias al escribir", sugerencias, "no apareció .suggest-widget");
    }

    comprobar(`${editor}: sin errores en consola`, errores.length === 0, errores.join(" | "));
    await pagina.close();
  }
  await navegador.close();
  srv.close();
  process.exit(fallos.length ? 1 : 0);
})();
