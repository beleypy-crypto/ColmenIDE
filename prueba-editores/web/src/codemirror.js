import { EditorView, basicSetup } from "codemirror";
import { Compartment, EditorState, Transaction } from "@codemirror/state";
import { indentUnit } from "@codemirror/language";
import {
  cursorCharLeft,
  cursorCharRight,
  cursorLineDown,
  cursorLineUp,
  indentMore,
  undo,
} from "@codemirror/commands";
import { python } from "@codemirror/lang-python";
import { javascript } from "@codemirror/lang-javascript";
import { java } from "@codemirror/lang-java";
import { cpp } from "@codemirror/lang-cpp";
import { rust } from "@codemirror/lang-rust";
import { oneDark } from "@codemirror/theme-one-dark";
import { instalar } from "./puente-editor.js";

const LENGUAJES = { python, javascript, java, cpp, rust };
const lenguaje = new Compartment();

const vista = new EditorView({
  parent: document.getElementById("editor"),
  state: EditorState.create({
    doc: "",
    extensions: [basicSetup, oneDark, indentUnit.of("    "), lenguaje.of([])],
  }),
});

const MOVIMIENTOS = {
  izquierda: cursorCharLeft,
  derecha: cursorCharRight,
  arriba: cursorLineUp,
  abajo: cursorLineDown,
};

instalar({
  cargar(texto, lenguajeId) {
    const crear = LENGUAJES[lenguajeId];
    // La carga de la muestra no entra en el historial: Deshacer nunca la borra.
    vista.dispatch({
      changes: { from: 0, to: vista.state.doc.length, insert: texto },
      effects: lenguaje.reconfigure(crear ? crear() : []),
      annotations: Transaction.addToHistory.of(false),
    });
  },
  // Escribe como el teclado: pasa por los manejadores de entrada del editor
  // (cierre y salto de paréntesis) y, si ninguno actúa, inserta el texto.
  insertar(texto) {
    const { from, to } = vista.state.selection.main;
    const porDefecto = () =>
      vista.state.update({
        changes: { from, to, insert: texto },
        selection: { anchor: from + texto.length },
        userEvent: "input.type",
        scrollIntoView: true,
      });
    const manejado = vista.state
      .facet(EditorView.inputHandler)
      .some((manejador) => manejador(vista, from, to, texto, porDefecto));
    if (!manejado) vista.dispatch(porDefecto());
  },
  // Tab inserta espacios hasta el siguiente múltiplo de 4, como Monaco y Sora.
  tab() {
    const seleccion = vista.state.selection.main;
    if (!seleccion.empty) {
      indentMore(vista);
      return;
    }
    const linea = vista.state.doc.lineAt(seleccion.head);
    const ancho = vista.state.facet(indentUnit).length;
    const columna = seleccion.head - linea.from;
    const espacios = " ".repeat(ancho - (columna % ancho));
    vista.dispatch({ ...vista.state.replaceSelection(espacios), userEvent: "input", scrollIntoView: true });
  },
  mover(direccion) {
    const comando = MOVIMIENTOS[direccion];
    if (comando) comando(vista);
  },
  deshacer() {
    undo(vista);
  },
  texto() {
    return vista.state.doc.toString();
  },
});
