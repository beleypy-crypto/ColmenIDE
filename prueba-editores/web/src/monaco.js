import * as monaco from "monaco-editor/editor/editor.api.js";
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
    editor.trigger("barra-teclas", "type", { text: texto });
  },
  tab() {
    editor.trigger("barra-teclas", "tab", null);
  },
  mover(direccion) {
    const accion = MOVIMIENTOS[direccion];
    if (accion) editor.trigger("barra-teclas", accion, null);
  },
  deshacer() {
    editor.trigger("barra-teclas", "undo", null);
  },
  texto() {
    return editor.getValue();
  },
});
