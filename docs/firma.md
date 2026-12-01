# Firma de las versiones publicadas

Desde la 1.9.0, los APK que se publican en *Releases* van firmados con la **clave propia de ColmenIDE**
(`colmenide-release.jks`, alias `colmenide`, RSA 4096, válida hasta 2125). Android solo instala una
actualización encima de otra si las dos llevan la misma firma, así que **siempre se firma con esta clave**.

- Huella SHA-256 del certificado (para comprobar que un APK es oficial):
  `81:0C:EB:BF:C1:EE:07:0F:3B:B1:24:12:DD:CA:CF:F9:D9:A8:F2:A4:51:1E:32:A8:1E:00:68:E4:7A:81:2F:E0`
  Se comprueba con `apksigner verify --print-certs ColmenIDE-x.y.z.apk`.
- La clave y su contraseña **no están en este repositorio** y nunca deben subirse. Las guarda el dueño del
  proyecto. Si se pierden, no se podrá publicar una actualización que se instale encima: cada usuario tendría
  que desinstalar y perder los datos de la app.

## Compilar una versión firmada

1. Pon la clave en una carpeta fuera del repositorio y crea un `firma.properties` (en la raíz del proyecto,
   ya ignorado por git, o en otra ruta indicada con la variable `COLMENIDE_FIRMA`):

   ```properties
   storeFile=/ruta/a/colmenide-release.jks
   storePassword=…
   keyAlias=colmenide
   keyPassword=…
   ```

2. `./gradlew :app:assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.

Sin `firma.properties`, el release se firma con la clave de depuración. Sirve para probar, pero ese APK no se
instala encima de las versiones publicadas.
