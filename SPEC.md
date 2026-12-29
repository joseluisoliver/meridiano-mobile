# Meridiano Mobile · Alcance y criterios de aceptación

Cliente Android e iOS con Kotlin Multiplatform y Compose Multiplatform. El [proyecto web](https://github.com/joseluisoliver/meridiano) es una referencia de solo lectura. El contrato se puede contrastar en [Arquitectura de Meridiano](https://github.com/joseluisoliver/meridiano/blob/main/docs/ARCHITECTURE.md) y en [las rutas de Laravel](https://github.com/joseluisoliver/meridiano/blob/main/backend/routes/web.php).

La primera entrega debe poder probarse sin credenciales con [el ejemplo de publicación](demo.json). El fichero procede de [tools/example.json](https://github.com/joseluisoliver/meridiano/blob/main/tools/example.json). Todos sus datos son ficticios.

## Experiencia de uso

Abre con dos opciones claras, «Probar la demo» y «Conectar con Meridiano». La demo debe funcionar desde el primer arranque en modo avión. Comparte las pantallas, lógica y validaciones con el modo conectado. Aísla sus datos, permite reiniciarla y nunca envíes sus cambios al servidor.

En el proyecto seleccionado usa navegación inferior con Resumen, Tablero y Horas. Permite cambiar de proyecto y acceder a ajustes y cierre de sesión desde la cabecera. Conserva el contexto al volver de una tarea.

- Resumen. Destaca «Qué desbloquea la entrega» con la tarea prioritaria, el motivo y acceso a su detalle. Compara horas reales y previstas, coste y presupuesto, saldo restante y margen. Muestra el reparto de tareas por estado y permite abrir el tablero ya filtrado. Distingue saldo de presupuesto y beneficio. Si no hay ingresos, muestra el margen sin valor.
- Tablero. En móvil usa pestañas por estado con recuentos y una lista de tarjetas legibles. En pantallas amplias utiliza columnas. Permite buscar por clave o título y filtrar por sprint y responsable. Ofrece un selector accesible para cambiar el estado, sin exigir arrastrar. Mantén el orden que devuelve el servidor.
- Detalle. Incluye clave, tipo, título, descripción, prioridad, responsable, sprint, vencimiento, horas previstas y reales, actividad superior y dependencias disponibles. Permite navegar a una predecesora y volver. Explica qué queda bloqueado sin inventar restricciones de transición.
- Horas. Lista partes por fecha con total del periodo y filtro «Mis horas». Desde una tarea permite registrar fecha, horas y nota. Acepta 1,5 y 1.5. Enseña la tarea y la duración antes de guardar. Evita dobles pulsaciones. Permite eliminar un parte con confirmación solo a quien tenga permiso. Refresca detalle, lista y resumen tras cada cambio.
- Ajustes. Incluye modo claro, oscuro y automático, servidor de desarrollo configurable, identidad de la sesión, última actualización, salida y reinicio de la demo. Diferencia de forma visible la demo y el servidor conectado.

Diseña una interfaz propia de Meridiano, cuidada y coherente con la web. Usa el violeta #6558F5 como punto de partida, superficies neutras, cifras fáciles de comparar y estados con texto e icono. Da prioridad a la siguiente decisión del usuario. Adapta el diseño a textos largos, tamaños de fuente grandes, zonas seguras, teclado y lectores de pantalla. Localiza cantidades, fechas y euros para España. Resuelve carga, vacío, error, reintento, sesión caducada y falta de red. Cada control visible debe funcionar.

## Demo verificable

Usa un proyecto ficticio de publicación de una app. Adapta la exportación de `demo.json` a modelos de dominio con IDs numéricos. El JSON exportado y la respuesta del workspace tienen formatos distintos. Usa las siguientes etiquetas en la interfaz en español.

- APP-1, Diseño, finalizada, 3 h estimadas.
- APP-2, Desplegar API, en revisión, 4 h, depende de APP-1.
- APP-3, Validar Android, pendiente, 2 h, depende de APP-2.
- APP-4, Validar iOS, pendiente, 2 h, depende de APP-2.
- APP-5, Publicar en tiendas, pendiente, 1 h, depende de APP-3 y APP-4.
- Presupuesto de 1.000 €, tarifa actual de 50 €/h. APP-1 tiene un parte de 3 h a 40 €/h y APP-2 otro de 3,5 h a 50 €/h. Usa solo personas ficticias.

El resumen inicial debe mostrar 6,5 de 12 h, 295 € de coste y 705 € de saldo. Explica que completar APP-2 desbloquea dos validaciones de inmediato y afecta a tres tareas pendientes distintas en total. Cuenta APP-5 una sola vez. Calcula el resultado a partir de las relaciones, sin fijar nombres ni resultados en la interfaz.

Al finalizar APP-2, APP-5 sigue esperando ambas validaciones. Al terminar solo APP-3, APP-4 pasa a ser el último requisito pendiente para publicar. Al registrar después 1,5 h en APP-4 a la tarifa actual, deben quedar 8 h reales, 370 € de coste y 630 € de saldo. Reiniciar la demo debe restaurar los valores iniciales. Convierte este recorrido en pruebas repetibles.

Para el ranking considera solo tareas pendientes con todos sus requisitos completados y con trabajo pendiente que dependa de ellas. Ordena por número de descendientes pendientes únicos, después por desbloqueos inmediatos y por último por clave. Detén la propagación en las tareas finalizadas. Ante un ciclo o una referencia inválida, muestra una advertencia y mantén disponible el resto del resumen.

## Integración con Laravel

Usa una URL base configurable y una sesión por origen. Envía Accept application/json y el tipo de contenido adecuado. Implementa el contrato real con Ktor y cookies de sesión. No inventes JWT, rutas ni servicios externos.

- GET /api/csrf devuelve token. Conserva la cookie y envía X-CSRF-TOKEN en las mutaciones, incluido el login.
- POST /api/login recibe email y password. Tanto el login como GET /api/me devuelven user y csrf_token. Actualiza la sesión y el token tras la autenticación. POST /api/logout puede responder 204.
- GET /api/projects devuelve los proyectos visibles. GET /api/projects/{projectId}/workspace incluye project, issues, sprints, members, time_entries, dependencies, history y metrics. Usa IDs numéricos para las rutas y claves como APP-2 para mostrar. Respeta nulos y campos adicionales.
- PATCH /api/projects/{projectId}/issues/{issueId} permite cambiar solo status. Usa todo, in_progress, review y done. Envía únicamente los campos modificados.
- POST /api/projects/{projectId}/issues/{issueId}/time-entries devuelve 201. Envía hours entre 0,01 y 24 con hasta dos decimales, work_date en YYYY-MM-DD sin fechas futuras según la zona de trabajo del servidor, por defecto Europe/Madrid, y note opcional de hasta 2.000 caracteres. El servidor asigna usuario y tarifa.
- DELETE /api/projects/{projectId}/time-entries/{entryId} devuelve 204. No inventes una ruta de edición de partes.
- Usa project.role. viewer consulta, editor cambia estados, añade partes y puede eliminar los propios. manager puede eliminar también los ajenos. El administrador global recibe acceso de manager. Respeta la decisión del servidor en cada operación.
- En modo conectado toma las métricas del servidor. Para los cálculos locales usa decimales exactos o enteros escalados, suma cada parte a su tarifa histórica y redondea una vez al final. No apliques retroactivamente la tarifa actual.

Gestiona los errores de red y las respuestas sin cuerpo. Ante un 419 explícito, renueva el CSRF y repite como máximo una vez. Si la sesión caduca, vuelve al acceso. Maneja 401, 403, 404, 422 con errores por campo, 429 y 5xx. Si una petición de escritura pierde su respuesta, recarga el workspace y pide comprobar el resultado antes de repetirla. No reenvíes automáticamente un parte de resultado incierto.

Usa HTTPS para conexiones reales. Permite desarrollo local mediante excepciones limitadas a debug. No guardes contraseñas ni registres cookies, tokens o datos privados. Mantén las sesiones en memoria o usa almacenamiento seguro de plataforma si las persistes. Al salir elimina sesión, caché y borradores privados. Evita mezclar usuarios, servidores, proyectos y demo.

## Arquitectura y funcionamiento sin conexión

Usa Kotlin Multiplatform, Compose Multiplatform, Material 3, MVVM y separación clara de presentación, dominio y datos. Comparte el código adecuado en commonMain y limita el código nativo a integraciones de plataforma. Usa Coroutines y StateFlow, Ktor Client, kotlinx.serialization, Koin y Room Multiplatform. Configura los motores de red, la base de datos y el arranque en ambas plataformas. Incluye el proyecto Android y el proyecto Xcode para simulador y dispositivo. Elige versiones estables compatibles, fíjalas en el catálogo de versiones e incluye el Gradle Wrapper completo.

La demo admite lectura y escritura locales persistentes. Para una sesión real válida permite consultar el último workspace disponible sin red, con fecha de actualización visible. Guarda como borrador local un parte que todavía no se haya enviado. Al reconectar, actualiza permisos y datos antes de que el usuario confirme el envío. Distingue «Borrador», «Pendiente de comprobar» y «Registrado». Los cambios de estado y eliminaciones reales requieren conexión. Ante pérdida de acceso, invalida los datos afectados. Evita que una respuesta tardía de otro proyecto sobrescriba el actual.

## Construcción y verificación

Empieza por un recorrido vertical que arranque y se pueda probar. Continúa con la integración, persistencia, accesibilidad y acabado visual. No te detengas al terminar el plan o al conseguir la primera compilación.

- Ejecuta pruebas comunes de cálculos, dependencias, permisos, coma decimal, fecha, filtros y estado de los formularios. Prueba que se aíslen las cuentas y que un doble toque no duplique horas.
- Usa Ktor MockEngine o un servidor de pruebas local para verificar rutas, cookies, renovación CSRF, validación, respuestas 201 y 204, errores y respuestas perdidas. Si puedes iniciar Meridiano en una instancia local desechable, verifica también una sesión completa con datos ficticios. Identifica aparte lo probado con dobles de prueba.
- Ejecuta pruebas de persistencia y un recorrido de interfaz cuando el entorno lo permita. Compila Android en debug, ejecuta las pruebas disponibles y revisa el resultado. Si dispones de emulador, prueba el recorrido de la demo y captura las pantallas reales.
- Configura GitHub Actions con comprobaciones en Linux para Android y pruebas compatibles, y en macOS para compilar iOS con Xcode en simulador sin credenciales de distribución. Usa los módulos, el esquema y los comandos reales del proyecto. Si Cloud carece de Xcode, deja preparado el flujo de macOS y un comando reproducible para comprobarlo en un Mac. Distingue siempre entre una prueba configurada y una ejecutada.
- Si falta un SDK, una dependencia o acceso de red, identifica la limitación, intenta una solución compatible con el entorno y continúa con las verificaciones independientes. No desactives pruebas para obtener un resultado favorable.
