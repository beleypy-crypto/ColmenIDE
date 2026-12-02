package dev.colmenide.app.proyectos

/**
 * Las lecciones de la plantilla «Aprende Python»: archivos cortos, comentados en español, que se ejecutan con ▶
 * y acaban con un RETO para practicar. Pensadas para quien empieza de cero desde el teléfono.
 */
internal val LECCIONES_PYTHON: Map<String, String> = linkedMapOf(
    "LEEME.md" to """
        |# Aprende Python con ColmenIDE
        |
        |Doce lecciones cortas para empezar de cero. Cada una es un archivo de la carpeta `lecciones/`:
        |
        |1. Ábrelo desde el explorador (☰).
        |2. Léelo: las líneas que empiezan con `#` son explicaciones; Python no las ejecuta.
        |3. Pulsa **▶ Ejecutar** y mira el resultado en la terminal.
        |4. Al final de cada lección hay un **RETO**. Cambia el código, vuelve a ejecutarlo y prueba.
        |
        |¿Te sale un error? Es normal: así se aprende. En la terminal, pulsa el botón de ColmenAgent
        |(«Explicar el error») y te lo explica en palabras sencillas.
        |
        || # | Lección | Aprendes |
        ||---|---------|----------|
        || 01 | Hola | `print` |
        || 02 | Variables | guardar datos con nombre |
        || 03 | Preguntar | `input` |
        || 04 | Números | sumar, restar, convertir con `int` |
        || 05 | Decisiones | `if`, `elif`, `else` |
        || 06 | Repetir con for | `for` y `range` |
        || 07 | Repetir con while | `while` |
        || 08 | Listas | guardar muchas cosas |
        || 09 | Diccionarios | buscar por nombre |
        || 10 | Funciones | crear tus propias órdenes |
        || 11 | Errores | `try` y `except` |
        || 12 | Juego | adivina el número |
        |""".trimMargin(),

    "lecciones/01_hola.py" to """
        |# Lección 1: tu primer programa
        |# print() muestra un texto en la terminal. El texto va entre comillas.
        |
        |print("¡Hola, mundo!")
        |print("Estoy programando desde mi teléfono.")
        |
        |# Los textos se pueden juntar con +
        |print("Hola, " + "colmena")
        |
        |# RETO: escribe un print con tu nombre y otro con tu comida favorita.
        |""".trimMargin(),

    "lecciones/02_variables.py" to """
        |# Lección 2: variables
        |# Una variable es una caja con nombre donde guardas un dato.
        |
        |nombre = "Ana"
        |edad = 20
        |
        |print(nombre)
        |print(edad)
        |
        |# Con f"..." metes variables dentro de un texto usando llaves { }
        |print(f"{nombre} tiene {edad} años.")
        |
        |# Una variable puede cambiar de valor:
        |edad = edad + 1
        |print(f"El año que viene tendrá {edad}.")
        |
        |# RETO: crea una variable ciudad y muestra "Vivo en ..." con ella.
        |""".trimMargin(),

    "lecciones/03_preguntar.py" to """
        |# Lección 3: preguntar al usuario
        |# input() espera a que escribas algo en la terminal y lo devuelve como texto.
        |
        |nombre = input("¿Cómo te llamas? ")
        |print(f"¡Encantado, {nombre}!")
        |
        |color = input("¿Cuál es tu color favorito? ")
        |print(f"El {color} es un gran color.")
        |
        |# RETO: pregunta también por su animal favorito y escribe una frase con las tres respuestas.
        |""".trimMargin(),

    "lecciones/04_numeros.py" to """
        |# Lección 4: números y operaciones
        |# + suma, - resta, * multiplica, / divide, ** es potencia y % es el resto.
        |
        |print(7 + 3)
        |print(7 - 3)
        |print(7 * 3)
        |print(7 / 2)
        |print(2 ** 10)
        |print(7 % 2)
        |
        |# input() siempre da texto: para hacer cuentas, conviértelo con int()
        |edad = int(input("¿Cuántos años tienes? "))
        |print(f"En 10 años tendrás {edad + 10}.")
        |
        |# RETO: pide dos números y muestra su suma y su multiplicación.
        |""".trimMargin(),

    "lecciones/05_decisiones.py" to """
        |# Lección 5: tomar decisiones con if
        |# Lo que va dentro del if (con 4 espacios de sangría) solo pasa si la condición se cumple.
        |
        |nota = int(input("¿Qué nota sacaste (0 a 10)? "))
        |
        |if nota >= 9:
        |    print("¡Excelente!")
        |elif nota >= 5:
        |    print("Aprobado.")
        |else:
        |    print("Toca estudiar un poco más.")
        |
        |# Comparaciones: ==  igual,  !=  distinto,  <  >  <=  >=
        |
        |# RETO: pregunta la edad y di si puede votar (18 o más) o cuántos años le faltan.
        |""".trimMargin(),

    "lecciones/06_repetir_for.py" to """
        |# Lección 6: repetir con for
        |# range(5) da los números 0, 1, 2, 3 y 4.
        |
        |for i in range(5):
        |    print(f"Vuelta número {i}")
        |
        |# range(1, 11) va del 1 al 10
        |for n in range(1, 11):
        |    print(f"7 x {n} = {7 * n}")
        |
        |# RETO: pide un número y muestra su tabla de multiplicar del 1 al 10.
        |""".trimMargin(),

    "lecciones/07_repetir_while.py" to """
        |# Lección 7: repetir con while
        |# while repite mientras la condición sea verdadera.
        |
        |cuenta = 3
        |while cuenta > 0:
        |    print(cuenta)
        |    cuenta = cuenta - 1
        |print("¡Despegue!")
        |
        |# Repetir hasta que el usuario escriba "salir"
        |texto = ""
        |while texto != "salir":
        |    texto = input("Escribe algo (o salir): ")
        |    print(f"Escribiste: {texto}")
        |
        |# RETO: pide números y ve sumándolos hasta que escriba 0; al final muestra el total.
        |""".trimMargin(),

    "lecciones/08_listas.py" to """
        |# Lección 8: listas
        |# Una lista guarda varias cosas en orden, entre corchetes [ ].
        |
        |frutas = ["mango", "fresa", "piña"]
        |print(frutas[0])  # la primera es la posición 0
        |
        |frutas.append("uva")  # añadir al final
        |print(f"Tengo {len(frutas)} frutas")
        |
        |for fruta in frutas:
        |    print(f"Fruta en la lista: {fruta}")
        |
        |if "fresa" in frutas:
        |    print("¡Hay fresa!")
        |
        |# RETO: haz una lista con 5 notas, muestra la más alta con max() y la media con sum() / len().
        |""".trimMargin(),

    "lecciones/09_diccionarios.py" to """
        |# Lección 9: diccionarios
        |# Un diccionario guarda pares clave: valor, como una agenda.
        |
        |telefonos = {"Ana": "555-1234", "Luis": "555-9876"}
        |print(telefonos["Ana"])
        |
        |telefonos["Marta"] = "555-0000"  # añadir
        |
        |for nombre, numero in telefonos.items():
        |    print(f"{nombre}: {numero}")
        |
        |buscado = input("¿De quién quieres el teléfono? ")
        |print(telefonos.get(buscado, "No lo tengo apuntado."))
        |
        |# RETO: haz un mini diccionario español → inglés de 5 palabras y tradúcele una al usuario.
        |""".trimMargin(),

    "lecciones/10_funciones.py" to """
        |# Lección 10: funciones
        |# Una función es una orden que inventas tú. Se crea con def y se usa por su nombre.
        |
        |def saludar(nombre):
        |    print(f"¡Hola, {nombre}!")
        |
        |
        |def area_rectangulo(base, altura):
        |    return base * altura
        |
        |
        |saludar("colmena")
        |saludar("mundo")
        |print(f"Área: {area_rectangulo(4, 3)}")
        |
        |# RETO: crea una función es_par(numero) que devuelva True o False y pruébala con varios números.
        |""".trimMargin(),

    "lecciones/11_errores.py" to """
        |# Lección 11: cuando algo sale mal
        |# Si escribes letras donde se espera un número, int() falla (ValueError).
        |# Con try / except atrapas el error y el programa sigue.
        |
        |while True:
        |    texto = input("Escribe tu edad: ")
        |    try:
        |        edad = int(texto)
        |        break
        |    except ValueError:
        |        print("Eso no es un número entero. Prueba otra vez.")
        |
        |print(f"Perfecto: {edad} años.")
        |
        |# Prueba a quitar el try/except y escribir letras: verás el error (Traceback).
        |# Luego pide a ColmenAgent que te lo explique.
        |
        |# RETO: haz una calculadora que divida dos números y avise si intentan dividir entre 0 (ZeroDivisionError).
        |""".trimMargin(),

    "lecciones/12_juego_adivina.py" to """
        |# Lección 12: tu primer juego
        |# Juntamos todo: variables, input, if, while y la librería random.
        |
        |import random
        |
        |secreto = random.randint(1, 100)
        |intentos = 0
        |
        |print("Pensé un número del 1 al 100. ¡Adivínalo!")
        |
        |while True:
        |    texto = input("Tu número: ")
        |    if not texto.isdigit():
        |        print("Escribe solo números.")
        |        continue
        |    numero = int(texto)
        |    intentos = intentos + 1
        |    if numero < secreto:
        |        print("Más alto ↑")
        |    elif numero > secreto:
        |        print("Más bajo ↓")
        |    else:
        |        print(f"¡Correcto! Lo lograste en {intentos} intentos.")
        |        break
        |
        |# RETO: limita el juego a 7 intentos y, si se acaban, muestra cuál era el número.
        |""".trimMargin(),
)
