# Decisiones y pendientes de los planes 4 a 7

Registro de las decisiones que tomé por mi cuenta al construir los planes 4–7 y de los
detalles menores que dejé para más adelante. Sale de los registros de trabajo y de las
revisiones finales de cada plan.

## Plan 4: proyectos y editor

**Arreglado tras la revisión final:**

- C1 (nuevo archivo vaciaba uno existente) — test_nuevo_archivo_no_vacia_uno_existente RED→GREEN (mutación comprobada), suite 176/176
- I1 (borradores huérfanos al renombrar/borrar; renombrar proyecto sin esperar guardados) — test_mover_borrar_y_listar_bajo, test_renombrado_mueve_borradores_de_archivos_cerrados, test_renombrar_cierra_antes_y_mueve_los_borradores, test_borrar_quita_los_borradores, test_olvidar_proyecto_espera_los_guardados RED→GREEN, suite 176/176
- I2 (sin recarga tras reconectar) — test_cambio_mientras_no_hay_conexion_se_recarga RED→GREEN (mutación comprobada), suite 176/176
- I3 (explorador vacío si falló la primera carga) — test_primera_carga_fallida_se_reintenta RED→GREEN, suite 176/176
- I4 (borradores tras cierre de Android no se mostraban) — test_borradores_del_proyecto_se_reabren RED→GREEN, suite 176/176
- M3 regraded (sin espera máxima) — test_borrador_y_guardado_con_escritura_continua RED→GREEN, suite 176/176
- M2 regraded (recarga pisaba lo tecleado) — test_recarga_no_pisa_lo_recien_tecleado RED→GREEN, suite 176/176
- M10 regraded (borrador escrito tras borrarlo) — Dispatchers.IO.limitedParallelism(1); sin prueba determinista (es orden entre hilos), suite 176/176
- M11 regraded (teclas de 44 dp) — padding fuera del área de 48 dp; interfaz, sin prueba JVM
- M9 regraded (IOException cerraba la app) — intentar captura IOException; sin prueba (difícil provocar memoria llena)

**Decisiones (qué decidí — por qué — qué cuesta si me equivoqué):**

- se trabaja directamente en la rama ccr-0d27c8dc-0zlqc7 (rama de desarrollo designada, no main) sin worktree — los planes 4–7 van seguidos y no hay otro trabajo en paralelo — si fuera un error, el historial de la rama lo deshace.
- validarNombre tiene un parámetro opcional permitirOcultos (para .gitignore/.env en el explorador) — el plan no lo preveía y el explorador lo necesita — coste nulo si sobra. Iconos: Material Symbols (Apache 2.0) convertidos a drawables por scripts/iconos.py — material3 ya no trae iconos y el extendido infla el APK.
- Pestanas tiene además activar(ruta) — hace falta para cambiar de pestaña y el plan no lo listaba — coste nulo. Nota: en esta tarea la fase roja fue por compilación (clases ausentes); se comprobó con una mutación de Pestanas.cerrar que las pruebas detectan el fallo.
- cerrar(ruta) es suspend (guarda antes de olvidar el documento) y hay además olvidarBajo(ruta) y descartarRecuperado(ruta) — el plan decía fun cerrar y no listaba los otros dos; la tarea 7 los necesita — coste nulo. Parámetro io inyectable para probar con tiempo virtual. Mutación (escribir sin modificado_esperado) hace fallar 2 pruebas de conflicto.
- TECLAS_BARRA y TeclaBarra en Tecla.kt (la prueba comprueba que estén todas las teclas del spec) y Modificadores.pulsar(tecla) en lugar de alternar — un solo método cubre encender y consumir — coste nulo.
- volver a Inicio no cierra el proyecto (las pestañas siguen al volver); se guarda todo al salir de la pantalla y en ON_STOP; renombrar o borrar el proyecto desde Inicio lo cierra antes (olvidarProyecto) — el plan no decía qué pasa al volver — si molesta, basta con llamar a cerrarProyecto al salir. EspacioViewModel recibe CanalPuente y Borradores en el constructor (sin interfaz aparte de ArchivosRemotos: las pruebas usan el puente real).
- subcomponentes TextMate sin gramática (markdown con go/php…) — se espera que queden sin resaltar; se comprueba en el teléfono — si dieran error, se quitan esas inclusiones.
- atajos Ctrl con texto en composición del Teclado Samsung — el tipo de entrada lo eligió el dueño; se comprueba en el teléfono — si Ctrl no funciona con predicción, se puede desactivar la composición.
- líneas muy largas (archivos minimizados) — se comprueba en el teléfono — coste: lentitud al abrir ese tipo de archivo.
- cursor tras redimensionar con el teclado — se comprueba en el teléfono.
- replaceAll con grupos inexistentes en la expresión — posible excepción en el hilo de Sora; se comprueba en el teléfono — coste: la búsqueda no reemplaza.
- asegurar() reinstala y reinicia el puente tras un fallo de conexión transitorio, lo que mataría las terminales — se cambia en el plan 5 (Tarea 3): antes de detener, se intenta arrancar y reconectar — hasta entonces, un fallo transitorio puede cerrar sesiones.
- límites de 16 MiB del WebSocket con archivos de casi 8 MiB muy escapados — diseño del plan 3; el puente responde con error — coste: no se guarda ese archivo concreto.
- resolución de st_mtime_ns — diseño del puente; prácticamente nunca dos escrituras en el mismo tic.
- npm pack al compilar — política del entorno de compilación; las versiones de npm son inmutables.
- la carpeta de trabajo del plan 4 (ledger e informe) se conserva hasta la entrega final en lugar de borrarla ahora — hace falta para el resumen final de decisiones — coste nulo (está fuera de git).

**Menores pendientes:**

- M1 vigilancias que se quedan vivas (doble vigilar al abrir con cliente caído; onCleared con viewModelScope ya cancelado)
- M4 abrir un archivo espera al guardado de la pestaña anterior (hasta 30 s si el puente no responde)
- M5 cerrar y reabrir una pestaña mientras se guarda deja un indicador de carga fijo
- M6 pequeños desajustes de estado en GuardadoDocumentos (guardando tras renombrar, resolver sin reprogramar, conflicto no se limpia si el texto coincide, binario tras «usar la del disco»)
- M7 archivos grandes: texto completo en cada tecla; gramáticas cargadas en el hilo principal la primera vez
- M8 el aviso de error siempre dice «Tus cambios están a salvo» y ofrece Reintentar aunque no aplique
- M12 el nombre del proyecto entra sin escapar en el <title> de las plantillas HTML
- M13 ON_STOP no fuerza los borradores pendientes (≤ 0,3 s de cambios si además el puente está caído)

## Plan 5: terminal, ejecución y vista previa

**Arreglado tras la revisión final:**

- I1 (reiniciar repetía respuestas al stdin) — test_reiniciar_no_repite_respuestas RED→GREEN
- I2 (al cambiar de pestaña el tamaño iba al PTY anterior) — orden de asignación en PanelTerminales; interfaz, sin prueba JVM
- I3 (tecla muerta de teclado físico cerraba la app) — test_tecla_muerta_se_combina_con_la_siguiente RED→GREEN
- I4 (aviso de web solo la primera vez; URL antes de registrar se perdía) — test_la_misma_web_avisa_en_cada_ejecucion RED→GREEN
- I5 (WebView sin onRenderProcessGone; enlaces file:/intent: abiertos fuera) — test_enlaces_externos_solo_web RED→GREEN; onRenderProcessGone sin prueba JVM
- I6 (adjuntar fallido dejaba la terminal congelada) — test_si_adjuntar_falla_se_reintenta RED→GREEN
- M8 regraded — MotorTerminal.recibir captura la excepción y se rehace con el historial; test_secuencia_rara_no_rompe
- M5 regraded — test_nombres_que_empiezan_por_guion RED→GREEN

**Decisiones (qué decidí — por qué — qué cuesta si me equivoqué):**

- misma rama ccr sin worktree, como el plan 4.
- entrega de eventos con tryEmit sobre un búfer de 512 y, si se desborda, aviso sintético (sesion.desincronizada para esa sesión, archivos.cambio con truncado=true para esa vigilancia) en lugar de emit con espera — esperar bloquearía el hilo de lectura de OkHttp y una llamada hecha desde un recolector se quedaría sin respuesta hasta el tiempo límite (30 s) — si fuera un error, se pierde salida solo hasta la resincronización con adjuntar.
- el puente publica la URL con «/» final (http://127.0.0.1:5173/); la prueba sigue al puente — coste nulo.
- MotorTerminal.redimensionar acepta además el tamaño de celda en píxeles y hay pegar(texto) (paste de Termux, con bracketed paste) — la vista los necesita — coste nulo. libtermux.so excluido: el APK no lo lleva (comprobado).
- el estado de TerminalesViewModel solo se toca en el hilo principal (los métodos públicos lanzan en viewModelScope o usan withContext(Main)); la salida que llega antes de registrar una sesión se guarda aparte (huérfana, hasta 256 KiB) y la de sesiones que se están readjuntando se aparta hasta tener el historial — sin esto se perdía la primera salida o el aviso de fin (lo mostró la prueba) — coste: con desincronización real puede repetirse un trozo de salida en pantalla.
- la interfaz de las tareas 3, 4 y 5 va en un solo commit (todas tocan PantallaEspacio) y entre medias están los arreglos de la revisión del plan 4 — coste: la revisión ve un rango común. La barra superior en pantallas de menos de 600 dp lleva Buscar/Deshacer/Rehacer/Guardar en el menú «⋮» para que quepan ▶ y Terminal — coste: un toque más en el teléfono. El reenganche del puente ya no reinstala ni detiene si basta con arrancar (decisión de la revisión del plan 4).
- se arreglan además M1 (una sola cadena de reintentos), M2 (reenganchar busca sesiones), M3 (estado del panel en el ViewModel) y M4 (la vista se suelta del motor al desmontarse) — pocas líneas y efecto real en el teléfono — coste: cambios sin prueba propia.
- teclados táctiles reales, ráfaga continua, selección parcial y zoom — se comprueban en la tablet con la lista 1.0.
- actualizar el puente a 0.1.1 cierra una vez las terminales abiertas (versión distinta → reinstalar) — pasa solo al instalar la 1.0 — coste: el dueño pierde las sesiones de ese momento.
- ▶ y colmenide.json ejecutan lo que diga el proyecto — es lo que pide §6.4.

**Menores pendientes:**

- M6 historial recortado a mitad de carácter/secuencia y el texto se desliza si llega salida mientras se mira el historial
- M7 ▶ ejecuta aunque haya archivos en conflicto o sin guardar; .colmenide/ solo está en el .gitignore de las plantillas nuevas; el diálogo de dependencias sale en cada ▶
- M9 búfer huérfano con huecos y sin limpieza
- M10 [::1] y https locales no pasan la política de red de la vista previa
- M11 pulsaciones durante una desconexión tardan o se pierden

## Plan 6: Git

**Decisiones (qué decidí — por qué — qué cuesta si me equivoqué):**

- Credenciales.toString oculta el token (no puede salir en registros por accidente) — coste nulo. La prueba de nombres con tildes crea el archivo por el puente: la JVM de pruebas usa ASCII para nombres de archivo.
- la cuenta de Git (usuario y token) se edita desde el engranaje de la pantalla Git (y en el plan 7 también desde Ajustes); la pista dice «Cuenta de Git» en lugar de «Ajustes → Git» — los Ajustes aún no existen — coste nulo. La salida de push/pull se ve en la propia pantalla Git y además como pestaña de terminal (seguir); GitViewModel sigue la sesión sondeando sesiones.listar cada 0,5 s hasta 30 min.

## Plan 7: lenguajes, ajustes y entrega 1.0 (con la revisión de los planes 6 y 7)

**Arreglado tras la revisión final:**

- I-1 (instalación «en curso» para siempre tras un corte) — test_un_corte_durante_la_instalacion_no_la_deja_colgada RED→GREEN
- I-2 (Preparar todo preparaba conflictos) — test_preparar_todo_no_toca_los_conflictos RED→GREEN
- I-3 (fusión imposible de terminar) — puente 0.1.1 con fusion_en_curso/origen (test_estado_informa_fusion_en_curso_y_origen), GitRemotoTest y commit habilitado en fusión
- I-4 (clonado sin cancelar) — test_clonar_se_puede_cancelar RED→GREEN; Cancelar en lenguajes y Detener en push/pull (sin prueba JVM)
- I-5 (token enviado a cualquier servidor) — test_el_token_solo_va_a_su_servidor, test_el_token_solo_va_al_servidor_del_origen RED→GREEN
- I-6 (tema claro ilegible) — paleta según el tema; contraste calculado ≥ 4,67:1 en todos los acentos; sin prueba automática de contraste
- M3 regraded — test_si_el_keystore_falla_no_se_cierra_la_app RED→GREEN
- M1 regraded — test_pistas_sin_falsos_positivos RED→GREEN
- M5 regraded — test_url_con_usuario_o_token_se_rechaza RED→GREEN

**Decisiones (qué decidí — por qué — qué cuesta si me equivoqué):**

- además se corrigen fondos oscuros fijos (configuración y Puente) que el tema claro dejaba ilegibles, y la barra de estado cambia de estilo con el tema — hacía falta para que el tema claro se pueda usar — coste nulo.
- la salida de pkg se ve con TerminalesViewModel.seguir (también aparece como pestaña en el panel de terminales) — reutiliza el motor y el reenganche — coste: una pestaña más. Las pruebas usan un pkg y un dpkg-query falsos en el PATH del puente de prueba.
- Robolectric sin nativeruntime-dist-compat (Maven Central devolvía 429 para ese archivo) y con GraphicsMode/SQLiteMode LEGACY — basta para comprobar que las pantallas se componen sin excepciones; no mide el dibujo real — coste: fallos que solo salen con gráficos reales no se detectan aquí.
- también M6/M7 (seguimiento con espera creciente, sesión desaparecida = fin, botones desactivados mientras opera) y M9 (lenguaje: sesión desaparecida → se mira el catálogo) — van con I-1/I-4 — coste nulo.
- pkg real de Termux, dependencias de rust, licencias, rendimiento de git status y cambio de tema en vivo de Sora — se comprueban en la tablet (lista 1.0).

**Menores pendientes:**

- M2 pull que necesita identidad: hay pista, no se abre el diálogo
- M4 la prueba del token no llega a usar el askpass
- M8 quitar un lenguaje puede quitar otros que dependen de él (rust/clang)
- M10 no se listan ramas remotas
- M11 validarRama acepta componentes como a/.b
- M12 el estado de Git puede leerse antes del último guardado
- M13 parpadeo de la barra de estado en tema claro al arrancar
- M14 seguir() pone en primer plano la pestaña de pkg/git
- M15 prueba de humo en modo LEGACY (no mide el dibujo real)
