# Reservas Escuela Escritora Marcela Paz

**Reservas (1.3).** En **Iniciar sesión**, usa `docente` o `inspectoria` y la contraseña del servicio. Las solicitudes se guardan primero en el teléfono y se envían a Render al recuperar internet. [Ensayo con modo avión y Neon](backend/reservas/README.md).

Aplicación Android desarrollada con **Kotlin**, **Jetpack Compose** y **Material 3** para gestionar reservas de espacios de una escuela, documentos e incidencias.

## Ejecutar

1. Abrir el repositorio en **Android Studio**.
2. Esperar la sincronización de Gradle.
3. Ejecutar en un emulador o teléfono con Android 8.0 (API 26) o superior.
4. Inicia sesión con internet al menos una vez para poder solicitar reservas sin red.

> El servicio usa dos cuentas de demostración compartidas por rol. Los perfiles locales siguen disponibles para documentos e incidencias.

## Funcionalidades de la versión 2

- **Perfiles:** Docente, UTP, Dirección, PIE e Inspectoría. Registro, inicio de sesión y edición de perfil.
- **Solicitudes de reservas:** calendario escolar y reloj de 24 horas. Valida capacidad, jornada, anticipación y conflictos.
- **Inspectoría:** aprueba o rechaza solicitudes y bloquea días completos por eventos.
- **Avisos:** consulta de avisos locales.
- **Incidencias:** registro de problemas, gravedad, adjuntos PDF/Word, fotos de galería y fotos tomadas con la cámara.
- **Documentos:** agregar PDF, Word, fotos de la galería y fotos tomadas con la cámara. Permite abrir y eliminar archivos.
- **Navegación:** menú lateral, barra inferior y resumen de reservas.

## Archivos principales

| Componente | Ubicación |
|---|---|
| Modelos y validaciones | `app/src/main/java/com/example/reservaescuela/model/Models.kt` |
| Almacenamiento local | `app/src/main/java/com/example/reservaescuela/data/LocalStore.kt` |
| Estado y lógica | `app/src/main/java/com/example/reservaescuela/ui/AppViewModel.kt` |
| Autenticación | `app/src/main/java/com/example/reservaescuela/ui/screens/AuthScreens.kt` |
| Reservas y bloqueos | `app/src/main/java/com/example/reservaescuela/ui/screens/AgendaScreen.kt` |
| Incidencias | `app/src/main/java/com/example/reservaescuela/ui/screens/IncidenciasScreen.kt` |
| Avisos y perfil | `app/src/main/java/com/example/reservaescuela/ui/screens/CuentaScreens.kt` |
| Navegación | `app/src/main/java/com/example/reservaescuela/ui/navigation/AppNavigation.kt` |
| Campos y archivos | `app/src/main/java/com/example/reservaescuela/ui/components/Components.kt` |

## Historial de desarrollo

La rama `main` conserva la primera versión. La rama `mejoras-v2` agrega funciones mediante commits separados:

1. Roles de usuarios.
2. Solicitudes de reservas y validaciones.
3. Aprobaciones, bloqueos y avisos.
4. Incidencias con adjuntos.
5. Documentación y correcciones.

## Limitaciones del prototipo

- Render guarda las reservas compartidas y los eventos en Neon. Los perfiles locales, documentos e incidencias siguen en el teléfono. [Servicios de materiales](backend/README.md).
- La sesión de reservas se guarda cifrada en el dispositivo. Los perfiles locales usan un hash.
- Los PDF, Word y fotos elegidos guardan la URI del archivo y necesitan mantener el permiso de lectura. Las fotos tomadas con la cámara se guardan en el almacenamiento interno de la aplicación.
- Antes de la entrega conviene comprobar la sincronización de Gradle, compilación y los flujos de registro, reservas, Inspectoría e incidencias en Android Studio.

## Entrega firmada

En `entrega/`, el APK sirve para instalar la aplicación en Android 8 o superior. El AAB es el paquete de publicación para Google Play. La rúbrica pide mostrar el APK firmado y explicar su generación (págs. 4 y 6).

Para repetir la entrega en Android Studio:

1. Ejecuta `.\gradlew.bat :app:testDebugUnitTest` y comprueba la variante `release`. El módulo `app` tiene habilitada la optimización con R8.
2. Abre **Build → Generate Signed App Bundle or APK**, selecciona **APK** y el módulo **app**.
3. Selecciona el almacén de firma privado y el alias `reserva-escuela`. Introduce la contraseña local, elige **release** y genera el APK.
4. Repite el asistente seleccionando **Android App Bundle** para generar el AAB con la misma llave.
5. Comprueba la firma del APK con `apksigner verify --verbose --print-certs ReservaEscuela-release.apk`. El comando muestra los esquemas verificados y la huella del certificado que puedes enseñar en la presentación. Para el AAB usa `jarsigner -verify -verbose -certs ReservaEscuela-release.aab`.

Para esta entrega se usaron las tareas Gradle `:app:assembleRelease` y `:app:bundleRelease`. Se comprobó la alineación del APK con `zipalign`, se firmó con `apksigner` y se firmó el AAB con `jarsigner`. La llave privada y su contraseña se conservan fuera del repositorio.
