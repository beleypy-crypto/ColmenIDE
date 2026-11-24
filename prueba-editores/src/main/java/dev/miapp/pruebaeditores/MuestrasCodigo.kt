package dev.miapp.pruebaeditores

enum class Lenguaje(val id: String, val extension: String, val nombre: String) {
    PYTHON("python", "py", "Python"),
    JAVASCRIPT("javascript", "js", "JavaScript"),
    JAVA("java", "java", "Java"),
    CPP("cpp", "cpp", "C++"),
    RUST("rust", "rs", "Rust"),
}

object MuestrasCodigo {

    fun muestra(lenguaje: Lenguaje): String = when (lenguaje) {
        Lenguaje.PYTHON -> PYTHON
        Lenguaje.JAVASCRIPT -> JAVASCRIPT
        Lenguaje.JAVA -> JAVA
        Lenguaje.CPP -> CPP
        Lenguaje.RUST -> RUST
    }

    /** Repite la muestra hasta tener exactamente [lineas] líneas. */
    fun generarArchivoGrande(lenguaje: Lenguaje, lineas: Int): String {
        val base = muestra(lenguaje).lines()
        return List(lineas) { base[it % base.size] }.joinToString("\n")
    }

    private val PYTHON = """
        # Muestra de Python 😀 (año, está, árbol)
        from dataclasses import dataclass


        @dataclass
        class Cancion:
            titulo: str
            duracion: int


        def suma(a, b):
            return a + b


        def main():
            canciones = [Cancion("Ñandú, canción", 215), Cancion("Árbol", 180)]
            for c in canciones:
                if c.duracion > 200:
                    print(f"{c.titulo}: larga")
            print(suma(2, 3))


        if __name__ == "__main__":
            main()
    """.trimIndent()

    private val JAVASCRIPT = """
        // Muestra de JavaScript 😀
        class Cancion {
          constructor(titulo, duracion) {
            this.titulo = titulo;
            this.duracion = duracion;
          }
        }

        function suma(a, b) {
          return a + b;
        }

        const canciones = [new Cancion("Ñandú, canción", 215), new Cancion("Árbol", 180)];
        for (const c of canciones) {
          if (c.duracion > 200) {
            console.log(`${'$'}{c.titulo}: larga`);
          }
        }
        console.log(suma(2, 3));
    """.trimIndent()

    private val JAVA = """
        // Muestra de Java 😀
        import java.util.List;

        public class Main {
            record Cancion(String titulo, int duracion) {}

            static int suma(int a, int b) {
                return a + b;
            }

            public static void main(String[] args) {
                List<Cancion> canciones = List.of(
                    new Cancion("Ñandú, canción", 215),
                    new Cancion("Árbol", 180));
                for (Cancion c : canciones) {
                    if (c.duracion() > 200) {
                        System.out.println(c.titulo() + ": larga");
                    }
                }
                System.out.println(suma(2, 3));
            }
        }
    """.trimIndent()

    private val CPP = """
        // Muestra de C++ 😀
        #include <iostream>
        #include <string>
        #include <vector>

        struct Cancion {
            std::string titulo;
            int duracion;
        };

        int suma(int a, int b) {
            return a + b;
        }

        int main() {
            std::vector<Cancion> canciones = {{"Ñandú, canción", 215}, {"Árbol", 180}};
            for (const auto& c : canciones) {
                if (c.duracion > 200) {
                    std::cout << c.titulo << ": larga\n";
                }
            }
            std::cout << suma(2, 3) << "\n";
            return 0;
        }
    """.trimIndent()

    private val RUST = """
        // Muestra de Rust 😀
        struct Cancion {
            titulo: String,
            duracion: u32,
        }

        fn suma(a: i32, b: i32) -> i32 {
            a + b
        }

        fn main() {
            let canciones = vec![
                Cancion { titulo: "Ñandú, canción".to_string(), duracion: 215 },
                Cancion { titulo: "Árbol".to_string(), duracion: 180 },
            ];
            for c in &canciones {
                if c.duracion > 200 {
                    println!("{}: larga", c.titulo);
                }
            }
            println!("{}", suma(2, 3));
        }
    """.trimIndent()
}
