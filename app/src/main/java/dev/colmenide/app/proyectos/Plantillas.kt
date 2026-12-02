package dev.colmenide.app.proyectos

/** Plantillas para crear un proyecto nuevo. */
enum class Plantilla(val titulo: String, val descripcion: String) {
    VACIO("Vacío", "Una carpeta vacía."),
    PYTHON("Python", "Un programa main.py con su entorno .venv (uv)."),
    APRENDE_PYTHON("Aprende Python", "12 lecciones cortas para empezar de cero, con un reto en cada una."),
    NODE("JavaScript (Node.js)", "Un programa index.js con package.json."),
    EXPRESS("Web con Express", "Un servidor web en Node.js con una página."),
    WEB("Web estática", "HTML, CSS y JavaScript sin servidor propio."),
    REACT("React con Vite", "Una web con React; se ve en la vista previa."),
    JAVA("Java", "Un programa Main.java."),
    CPP("C++", "Un programa main.cpp con CMake."),
    RUST("Rust", "Un programa con Cargo."),
}

private const val SALUDO = "¡Hola desde ColmenIDE!"

/** Nombre de paquete para Cargo y CMake: minúsculas, letras, números y «_», empieza por letra. */
fun nombrePaqueteRust(proyecto: String): String =
    proyecto.lowercase()
        .map { if (it in 'a'..'z' || it in '0'..'9') it else '_' }
        .joinToString("")
        .replace(Regex("_+"), "_")
        .trimStart { it !in 'a'..'z' }
        .trimEnd('_')
        .ifEmpty { "app" }

/** Nombre de paquete para npm: minúsculas, letras, números y «-». */
fun nombrePaqueteNpm(proyecto: String): String =
    proyecto.lowercase()
        .map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }
        .joinToString("")
        .replace(Regex("-+"), "-")
        .trim('-')
        .ifEmpty { "app" }

/** Nombre de proyecto de Python (PEP 508): minúsculas, letras, números, «-» y «_». */
fun nombrePaquetePython(proyecto: String): String =
    proyecto.lowercase()
        .map { if (it in 'a'..'z' || it in '0'..'9' || it == '_') it else '-' }
        .joinToString("")
        .replace(Regex("-+"), "-")
        .trim('-', '_')
        .ifEmpty { "app" }

/** Archivos de la plantilla: ruta relativa al proyecto → contenido. */
fun Plantilla.archivos(proyecto: String): Map<String, String> = when (this) {
    Plantilla.VACIO -> emptyMap()
    Plantilla.PYTHON -> mapOf(
        "main.py" to """
            |def main():
            |    print("$SALUDO")
            |
            |
            |if __name__ == "__main__":
            |    main()
            |""".trimMargin(),
        // Proyecto de uv: «uv add paquete» en la terminal y ▶ con «uv run».
        "pyproject.toml" to """
            |[project]
            |name = "${nombrePaquetePython(proyecto)}"
            |version = "0.1.0"
            |requires-python = ">=3.12"
            |dependencies = []
            |""".trimMargin(),
        ".gitignore" to "__pycache__/\n.venv/\n*.pyc\n.colmenide/\n",
    )
    Plantilla.APRENDE_PYTHON -> LECCIONES_PYTHON + mapOf(
        "pyproject.toml" to """
            |[project]
            |name = "${nombrePaquetePython(proyecto)}"
            |version = "0.1.0"
            |requires-python = ">=3.12"
            |dependencies = []
            |""".trimMargin(),
        ".gitignore" to "__pycache__/\n.venv/\n*.pyc\n.colmenide/\n",
    )
    Plantilla.NODE -> mapOf(
        "package.json" to """
            |{
            |  "name": "${nombrePaqueteNpm(proyecto)}",
            |  "version": "1.0.0",
            |  "private": true,
            |  "type": "module",
            |  "scripts": {
            |    "start": "node index.js"
            |  }
            |}
            |""".trimMargin(),
        "index.js" to "console.log(\"$SALUDO\");\n",
        ".gitignore" to "node_modules/\n.colmenide/\n",
    )
    Plantilla.EXPRESS -> mapOf(
        "package.json" to """
            |{
            |  "name": "${nombrePaqueteNpm(proyecto)}",
            |  "version": "1.0.0",
            |  "private": true,
            |  "type": "module",
            |  "scripts": {
            |    "start": "node server.js"
            |  },
            |  "dependencies": {
            |    "express": "^5.1.0"
            |  }
            |}
            |""".trimMargin(),
        "server.js" to """
            |import express from "express";
            |
            |const app = express();
            |const puerto = 3000;
            |
            |app.use(express.static("public"));
            |
            |app.get("/api/saludo", (req, res) => {
            |  res.json({ mensaje: "$SALUDO" });
            |});
            |
            |app.listen(puerto, "127.0.0.1", () => {
            |  console.log(`Servidor listo en http://127.0.0.1:${'$'}{puerto}`);
            |});
            |""".trimMargin(),
        "public/index.html" to """
            |<!doctype html>
            |<html lang="es">
            |  <head>
            |    <meta charset="utf-8">
            |    <meta name="viewport" content="width=device-width, initial-scale=1">
            |    <title>$proyecto</title>
            |  </head>
            |  <body>
            |    <h1 id="saludo">Cargando…</h1>
            |    <script>
            |      fetch("/api/saludo")
            |        .then((r) => r.json())
            |        .then((d) => { document.getElementById("saludo").textContent = d.mensaje; });
            |    </script>
            |  </body>
            |</html>
            |""".trimMargin(),
        ".gitignore" to "node_modules/\n.colmenide/\n",
    )
    Plantilla.WEB -> mapOf(
        "index.html" to """
            |<!doctype html>
            |<html lang="es">
            |  <head>
            |    <meta charset="utf-8">
            |    <meta name="viewport" content="width=device-width, initial-scale=1">
            |    <title>$proyecto</title>
            |    <link rel="stylesheet" href="estilos.css">
            |  </head>
            |  <body>
            |    <h1>$SALUDO</h1>
            |    <button id="boton">Púlsame</button>
            |    <p id="contador">0</p>
            |    <script src="app.js"></script>
            |  </body>
            |</html>
            |""".trimMargin(),
        "estilos.css" to """
            |body {
            |  font-family: sans-serif;
            |  margin: 2rem;
            |  background: #22180c;
            |  color: #fff3d1;
            |}
            |
            |button {
            |  font-size: 1.2rem;
            |  padding: 0.6rem 1.2rem;
            |}
            |""".trimMargin(),
        "app.js" to """
            |let veces = 0;
            |document.getElementById("boton").addEventListener("click", () => {
            |  veces += 1;
            |  document.getElementById("contador").textContent = veces;
            |});
            |""".trimMargin(),
        ".gitignore" to ".colmenide/\n",
    )
    Plantilla.REACT -> mapOf(
        "package.json" to """
            |{
            |  "name": "${nombrePaqueteNpm(proyecto)}",
            |  "version": "0.0.0",
            |  "private": true,
            |  "type": "module",
            |  "scripts": {
            |    "dev": "vite --host 127.0.0.1",
            |    "build": "vite build",
            |    "preview": "vite preview --host 127.0.0.1"
            |  },
            |  "dependencies": {
            |    "react": "^19.0.0",
            |    "react-dom": "^19.0.0"
            |  },
            |  "devDependencies": {
            |    "@vitejs/plugin-react": "^5.0.0",
            |    "vite": "^7.0.0"
            |  }
            |}
            |""".trimMargin(),
        "vite.config.js" to """
            |import { defineConfig } from "vite";
            |import react from "@vitejs/plugin-react";
            |
            |export default defineConfig({
            |  plugins: [react()],
            |});
            |""".trimMargin(),
        "index.html" to """
            |<!doctype html>
            |<html lang="es">
            |  <head>
            |    <meta charset="utf-8">
            |    <meta name="viewport" content="width=device-width, initial-scale=1">
            |    <title>$proyecto</title>
            |  </head>
            |  <body>
            |    <div id="root"></div>
            |    <script type="module" src="/src/main.jsx"></script>
            |  </body>
            |</html>
            |""".trimMargin(),
        "src/main.jsx" to """
            |import { StrictMode } from "react";
            |import { createRoot } from "react-dom/client";
            |import App from "./App.jsx";
            |import "./App.css";
            |
            |createRoot(document.getElementById("root")).render(
            |  <StrictMode>
            |    <App />
            |  </StrictMode>,
            |);
            |""".trimMargin(),
        "src/App.jsx" to """
            |import { useState } from "react";
            |
            |export default function App() {
            |  const [veces, setVeces] = useState(0);
            |  return (
            |    <main>
            |      <h1>$SALUDO</h1>
            |      <button onClick={() => setVeces(veces + 1)}>Pulsado {veces} veces</button>
            |    </main>
            |  );
            |}
            |""".trimMargin(),
        "src/App.css" to """
            |body {
            |  font-family: sans-serif;
            |  margin: 2rem;
            |  background: #22180c;
            |  color: #fff3d1;
            |}
            |""".trimMargin(),
        ".gitignore" to "node_modules/\ndist/\n.colmenide/\n",
    )
    Plantilla.JAVA -> mapOf(
        "Main.java" to """
            |public class Main {
            |    public static void main(String[] args) {
            |        System.out.println("$SALUDO");
            |    }
            |}
            |""".trimMargin(),
        ".gitignore" to "*.class\ntarget/\nbuild/\n.colmenide/\n",
    )
    Plantilla.CPP -> mapOf(
        "main.cpp" to """
            |#include <iostream>
            |
            |int main() {
            |    std::cout << "$SALUDO" << std::endl;
            |    return 0;
            |}
            |""".trimMargin(),
        "CMakeLists.txt" to """
            |cmake_minimum_required(VERSION 3.16)
            |project(${nombrePaqueteRust(proyecto)} CXX)
            |
            |set(CMAKE_CXX_STANDARD 20)
            |set(CMAKE_CXX_STANDARD_REQUIRED ON)
            |
            |add_executable(main main.cpp)
            |""".trimMargin(),
        ".gitignore" to "build/\n.colmenide/\n",
    )
    Plantilla.RUST -> mapOf(
        "Cargo.toml" to """
            |[package]
            |name = "${nombrePaqueteRust(proyecto)}"
            |version = "0.1.0"
            |edition = "2021"
            |
            |[dependencies]
            |""".trimMargin(),
        "src/main.rs" to """
            |fn main() {
            |    println!("$SALUDO");
            |}
            |""".trimMargin(),
        ".gitignore" to "target/\n.colmenide/\n",
    )
}
