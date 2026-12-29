# Meridiano Mobile

Aplicación Android e iOS de Meridiano en Kotlin Multiplatform y Compose Multiplatform. El resumen calcula qué actividad libera más trabajo, el tablero permite cambiar su estado y el detalle abre el registro de horas.

## Probar la demo en 60 segundos

Con la aplicación instalada, activa el modo avión y elige **Probar la demo**. No requiere cuenta ni descargas. Si ya practicaste el recorrido, usa **Ajustes → Reiniciar la demo**.

| Tiempo | Acción | Qué comprobar |
| --- | --- | --- |
| 0–10 s | Abre Resumen | 6,5 de 12 h, 295 € de coste y 705 € de saldo. Completar APP-2 permite validar Android e iOS. Hay tres tareas afectadas, contando la publicación una sola vez. |
| 10–20 s | Pulsa Desplegar API y cambia En revisión a Finalizada. Vuelve. | APP-3 y APP-4 siguen siendo necesarias para publicar. |
| 20–30 s | Abre Validar Android desde Resumen, marca Finalizada y vuelve. | Validar iOS es ahora el último requisito de APP-5. |
| 30–50 s | Abre Validar iOS, pulsa Registrar horas, introduce 1,5 y toca Revisar parte y Guardar. | El detalle recoge la duración. Horas muestra el parte de hoy a 50 €/h. |
| 50–60 s | Vuelve a Resumen | 8 de 12 h, 370 € de coste y 630 € de saldo. |

El reinicio restaura la exportación original y mantiene la apariencia. **Salir de la demo** conserva los cambios en el dispositivo.

### Capturas del recorrido

Interfaz compartida ejecutada con Compose en la JVM a 390 × 800. Las capturas muestran el resumen inicial y el tablero y los partes tras registrar 1,5 h. También están disponibles el [inicio](docs/capturas/inicio.png) y el [detalle](docs/capturas/tarea.png).

| Resumen | Tablero | Horas |
| --- | --- | --- |
| ![Resumen de entrega](docs/capturas/resumen.png) | ![Tareas pendientes](docs/capturas/tablero.png) | ![Partes registrados](docs/capturas/horas.png) |

## Construcción desde un clon limpio

Usa la rama `feat/meridiano-mobile`, JDK 17 y el Wrapper incluido. La primera compilación descarga Gradle y las dependencias. Las versiones se fijan en [el catálogo](gradle/libs.versions.toml). El módulo compartido y la aplicación Android se llaman `:app`. Las órdenes se ejecutan desde la raíz.

### Android

Instala Android SDK Platform 35, Build Tools 35.0.0 y Platform Tools desde Android Studio. Define `ANDROID_HOME` o usa `sdk.dir` en `local.properties`. Selecciona un dispositivo físico o emulador Android 8 (API 26) o posterior. Abre la raíz en Android Studio y ejecuta **app**, o usa lo siguiente.

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n es.meridiano.mobile/es.meridiano.MainActivity
```

En Windows usa `gradlew.bat`. Si ya hay una instalación firmada con otra clave de desarrollo, Android impedirá actualizarla. Usa otro emulador o conserva los datos necesarios antes de desinstalarla.

### iOS

En macOS usa Xcode 16.4, el SDK de iOS, un simulador iOS 16 o posterior y JDK 17. Abre `iosApp/Meridiano.xcodeproj`, selecciona el esquema compartido **Meridiano** y pulsa Run. La fase de compilación invoca `:app:embedAndSignAppleFrameworkForXcode` para incorporar el framework estático `Shared`. Para compilar sin firma en un Mac con Apple Silicon o en el flujo de macOS usa este comando.

```sh
xcodebuild -project iosApp/Meridiano.xcodeproj -scheme Meridiano \
  -configuration Debug -destination 'generic/platform=iOS Simulator' \
  ARCHS=arm64 ONLY_ACTIVE_ARCH=NO CODE_SIGNING_ALLOWED=NO build
```

Para un simulador Intel cambia la arquitectura a `x86_64`. Para un dispositivo selecciona el equipo de desarrollo y la firma de tu cuenta en Xcode. No se incluyen perfiles de distribución. Si Xcode no localiza Java, comprueba `/usr/libexec/java_home -v 17` y el JDK que ve la fase de Gradle. Si la configuración de Android impide sincronizar Gradle, configura el SDK Android como se indica arriba.

## Conectar con el servidor

Elige **Conectar con Meridiano** e introduce únicamente el origen (esquema, host y puerto), sin ruta, credenciales ni sufijo `/api`. La conexión real requiere HTTPS con certificado válido. En desarrollo usa un backend desechable y cuentas ficticias. En la copia local del backend, una vez instaladas sus dependencias y configuradas la clave, base de datos, sesiones y datos de prueba, sirve Laravel en el puerto 8765.

```sh
php -S 127.0.0.1:8765 -t public public/index.php
```

| Cliente debug | Origen |
| --- | --- |
| Emulador de Android Studio | `http://10.0.2.2:8765` |
| Simulador de iOS | `http://localhost:8765` |
| Dispositivo físico o Release | Origen HTTPS accesible desde el dispositivo |

Comprueba que `GET /api/csrf` devuelve JSON y una cookie. Un 404 puede indicar que estás apuntando a la interfaz web sin proxy de API. Si se repite el 419, revisa el dominio, el atributo Secure de la cookie y las sesiones de la instancia local. Mantén HTTPS y las cookies seguras en producción. La zona de trabajo asumida es `Europe/Madrid`, valor predeterminado de `APP_WORK_TIMEZONE`. El servidor tiene la última palabra sobre fechas y permisos.

El menú de la cabecera permite cambiar entre proyectos visibles. Los ajustes muestran la identidad y el origen. Para cambiar de servidor, introduce la nueva dirección en Ajustes y confirma la salida. El acceso de lectura permite consultar. Un editor puede cambiar estados, registrar horas y eliminar las propias. El responsable o administrador puede retirar también partes ajenos.

### Sin red

- La demo se escribe de forma atómica en Room con SQLite y funciona tras cerrar y volver a abrir la aplicación. Nunca crea un cliente HTTP.
- En una sesión conectada, **Actualizar** detecta la caída del servidor. Se conserva en memoria el último espacio leído por proyecto con su hora de actualización. No existe una cola de cambios de estado o eliminaciones.
- En una tarea, **Guardar borrador** conserva el parte localmente durante esa sesión. Al recuperar la red, **Reintentar** y **Revisar parte** vuelven a consultar datos y permisos antes de confirmar. Un borrador no se suma al total. Se conserva uno por tarea.
- **Pendiente de comprobar** indica una escritura sin resultado seguro. Consulta Horas, compara los registros y marca la comprobación antes de decidir si corresponde crear otro parte. No hay reenvío automático. Un 419 explícito sí admite una renovación de CSRF y un único reintento.
- Cerrar sesión, perder la sesión o finalizar el proceso elimina cookies, caché y borradores privados. Perder el acceso a un proyecto invalida su copia. Solo el tema y la demo sobreviven en disco. La contraseña se vacía al enviar el formulario.

## Pruebas

```sh
./gradlew :app:desktopTest :app:testDebugUnitTest :app:assembleDebug
```

El destino JVM de escritorio sirve para comprobar el código común, Room con reapertura de un fichero SQLite y el recorrido de Compose en una escena de tamaño móvil. Las imágenes de esa prueba se escriben en `app/build/screens/`. Los informes HTML se generan en `app/build/reports/tests/`. Android vuelve a ejecutar las pruebas comunes en la JVM de pruebas unitarias. Los tests del cliente usan MockEngine para cookies, rutas, 419, errores y respuestas perdidas. Los del modelo usan un servidor simulado con latencia y cambios de permisos.

**Integración opcional con Laravel.** Solo en una instancia local desechable inicializada con DemoSeeder y el proyecto ATL. La prueba cambia y restaura el estado, provoca un 422, añade y retira un parte, comprueba las métricas y cierra sesión. Queda actividad en el historial de la instancia. Define en el entorno de la prueba `MERIDIANO_TEST_URL` (por ejemplo `http://localhost:8765`), `MERIDIANO_TEST_EMAIL` y `MERIDIANO_TEST_PASSWORD` para una cuenta ficticia responsable. Sin la URL se omite únicamente esta prueba de integración externa.

```sh
./gradlew :app:desktopTest --tests '*LaravelIntegrationTest' --rerun
```

[Android en Linux](.github/workflows/android.yml) usa el Wrapper, las dos suites y el ensamblado debug. [iOS en macOS](.github/workflows/ios.yml) compila el esquema para simulador. Los flujos no distribuyen la aplicación.

## Arquitectura

```text
MainActivity (Android)     SwiftUI → MainViewController (iOS)
                ↘            ↙
            Compose + Material 3
                     ↓
         ProjectModel + StateFlow
             ↙               ↘
   Dominio y demo           LaravelApi
   Room + SQLite       Ktor + cookies en memoria
                       OkHttp / Darwin
```

- **Presentación** en [ui](app/src/commonMain/kotlin/es/meridiano/ui). El ViewModel coordina una operación de sesión o proyecto a la vez. La navegación guarda sección, consulta y filtros al abrir una tarea. Koin construye un grafo por modelo raíz.
- **Dominio** en [domain](app/src/commonMain/kotlin/es/meridiano/domain). Gradle incorpora [demo.json](demo.json) al binario. El adaptador enlaza las claves con identificadores numéricos y añade traducciones, sprints y personas ficticias. Se detectan ciclos y referencias inexistentes. Para cada candidato se cuentan descendientes pendientes únicos sin atravesar tareas terminadas. Desempatan las liberaciones inmediatas y la clave.
- **Datos** en [data](app/src/commonMain/kotlin/es/meridiano/data). La respuesta del servidor usa sus propias métricas. La demo almacena centésimas y redondea una vez después de sumar cada parte por su coste horario histórico. Saldo es presupuesto menos coste. Beneficio es ingreso menos coste. Sin ingresos no se calcula el margen.
- **Referencia** revisada en [Meridiano web, commit 7351b07](https://github.com/joseluisoliver/meridiano/tree/7351b070efe58a02d51292d83a3a5868da28e418). Se contrastaron la arquitectura, las rutas, los controladores de cuentas, proyectos y tareas, ProjectData, ProjectMetrics, el cliente y tipos TypeScript y el informe de entrega Python. Los criterios de aceptación están en [SPEC.md](SPEC.md).
