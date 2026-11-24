import * as monaco from "monaco-editor/editor/editor.api.js";
import "monaco-editor/features/register.all.js";
import "monaco-editor/languages/definitions/python/register.js";
import "monaco-editor/languages/definitions/javascript/register.js";
import "monaco-editor/languages/definitions/java/register.js";
import "monaco-editor/languages/definitions/cpp/register.js";
import "monaco-editor/languages/definitions/rust/register.js";
import EditorWorker from "monaco-editor/editor/editor.worker.js?worker";
import { instalar } from "./puente-editor.js";

self.MonacoEnvironment = { getWorker: () => new EditorWorker() };

const editor = monaco.editor.create(document.getElementById("editor"), {
  value: "",
  language: "plaintext",
  theme: "vs-dark",
  automaticLayout: true,
  minimap: { enabled: false },
  fontSize: 15,
  wordWrap: "off",
  tabSize: 4,
  insertSpaces: true,
});

// Monaco solo aplica cierre y salto de paréntesis a lo que llega del "keyboard";
// la barra de teclas se identifica así para escribir como el teclado.
const MOVIMIENTOS = {
  izquierda: "cursorLeft",
  derecha: "cursorRight",
  arriba: "cursorUp",
  abajo: "cursorDown",
};

instalar({
  cargar(texto, lenguajeId) {
    const modelo = editor.getModel();
    monaco.editor.setModelLanguage(modelo, lenguajeId);
    modelo.setValue(texto);
  },
  insertar(texto) {
    editor.trigger("keyboard", "type", { text: texto });
  },
  tab() {
    editor.trigger("keyboard", "tab", null);
  },
  mover(direccion) {
    const accion = MOVIMIENTOS[direccion];
    if (accion) editor.trigger("keyboard", accion, null);
  },
  deshacer() {
    editor.trigger("keyboard", "undo", null);
  },
  texto() {
    return editor.getValue();
  },
});
