import { EditorView, basicSetup } from "codemirror";
import { Compartment, EditorState } from "@codemirror/state";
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
    vista.dispatch({
      changes: { from: 0, to: vista.state.doc.length, insert: texto },
      effects: lenguaje.reconfigure(crear ? crear() : []),
    });
  },
  insertar(texto) {
    vista.dispatch(vista.state.replaceSelection(texto));
  },
  tab() {
    if (vista.state.selection.main.empty) {
      vista.dispatch(vista.state.replaceSelection(vista.state.facet(indentUnit)));
    } else {
      indentMore(vista);
    }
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
