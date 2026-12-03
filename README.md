# Vendia

Aplicación Android para supervisar pedidos, ubicar productos, consultar existencias y gestionar asistencia en una tienda con almacén. Proyecto final de **Programación en Móviles · TECSUP**.

## Abrir y ejecutar

1. Abre la raíz de este repositorio en Android Studio con soporte para **Android Gradle Plugin 9.3.3**.
2. Instala **Android SDK Platform 37.0** y **Android SDK Build-Tools 36.0.0** en SDK Manager.
3. Selecciona **JDK 25** como Gradle JDK y sincroniza. El proyecto usa el wrapper de **Gradle 9.5.0**.
4. Selecciona la configuración **app**. Ejecuta en Android **API 26 o superior**. Si usas un teléfono, activa la depuración USB y autoriza tu equipo.
5. En **Iniciar sesión**, escribe el correo y la contraseña de tu cuenta Firebase para abrir el panel de tu rol. Para las operaciones pendientes de migración, accede con tu cuenta anterior mediante **Usar servidor Django**. Para practicar, elige **Probar con datos de ejemplo** y selecciona un perfil.

Configura Authentication y Firestore siguiendo la [guía de migración a Firebase](docs/firebase.md). El modo demostración funciona sin servidor. Puedes crear un pedido ficticio en Ventas y prepararlo al cambiar a Almacén. Los datos de ejemplo se mantienen en memoria mientras el proceso sigue activo. Usa el [código de ejemplo](docs/evidencias/codigo-demo.png) para probar el lector desde otro dispositivo o escribe el SKU `ABA-001`.

## Funciones

| Módulo | Comportamiento |
| --- | --- |
| Acceso | Correo y contraseña con Firebase Authentication y verificación del perfil en Firestore. Acceso a Django y modo demostración disponibles durante la migración. |
| Cuentas Firebase | Directorio de Ventas y Almacén, edición de perfiles, activación de acceso y turnos. El alta en Authentication se realiza desde Firebase Console. |
| Inicio | Métricas de pedidos e inventario, tendencia de siete días, actividad y accesos con filtros. |
| Pedidos | Búsqueda, historial, asignación, preparación y entrega de pedidos importados a Firestore. La creación y cancelación con stock siguen en Django durante la migración. |
| Inventario | Fotos con Coil, alertas por stock bajo, ficha con zona, pasillo y estante, escáner y ajuste de existencias para administración. |
| Mapa de ubicaciones | Tiendas, sucursales y almacenes guardados en el dispositivo. Incluye marcadores en Maps Compose y la acción **Cómo llegar**. |
| Mapa del almacén | Plano interno con estantes seleccionables, zoom y búsqueda por nombre o SKU. Usa las ubicaciones registradas y el stock del catálogo de Django. |
| Asistencia | Estado del turno, solicitudes de entrada y salida, historial de jornadas y aprobación o rechazo por administración. |
| Avisos | Bandeja operativa, lectura sincronizada, comprobaciones de Firestore en segundo plano y recordatorios opcionales de pausa. |
| Perfil | Cuenta, consultas recientes, permisos de avisos y configuración de servicios. |
| Widget | Resumen de pedidos pendientes y alertas con acceso a la app. Muestra un estado de acceso o sin datos cuando corresponde. |
| Vendia IA | Chat con Gemini mediante Firebase AI Logic y App Check, con cifras autorizadas por el rol. La ruta anterior usa la extensión Django. |

## Tecnologías y arquitectura

**Kotlin**, **Jetpack Compose**, **Material 3** y **Navigation Compose** componen la interfaz. Los **ViewModels** coordinan eventos y publican un **StateFlow** que la pantalla observa según su ciclo de vida. **Retrofit**, **OkHttp** y **Gson** hablan con Django REST, **Room** conserva consultas de lectura y **DataStore** guarda preferencias. **WorkManager** ejecuta trabajo diferido, **Glance** renderiza el widget, **ZXing** lee los códigos, **Coil** carga las imágenes y **Maps Compose** muestra las ubicaciones. Firebase Cloud Messaging es opcional.

```text
ui/ y navigation/       Pantallas, componentes, tema y rutas
viewmodel/              Estados de presentación y eventos
domain/                 Contratos, modelos y roles
data/remote/            API, DTO, mapeos, cookies y CSRF
data/local/             Room, DataStore y Android Keystore
data/repository/        Sesión y fuentes Firebase, Django y demostración
notifications/          Canales, trabajos diferidos y Firebase
widget/                 Widget Glance
integration/django/     Extensiones opcionales de Gemini y Firebase
```

El repositorio entrega al ViewModel el resultado de cada lectura o acción. El servidor autoriza y confirma las escrituras. Ante un error de red, algunas pantallas pueden mostrar una copia identificada con su fecha, con las acciones deshabilitadas. Las copias y las consultas recientes se eliminan al cerrar sesión. Las cookies persistentes viajan solo al origen HTTPS configurado y se cifran en el dispositivo con Android Keystore.

## Servicios externos

- **Control360**. Usa el servidor Django del [proyecto web](https://github.com/alexvilcaq-creator/Control360). El [contrato e instrucciones de HTTPS](docs/integracion.md#servidor-control360) explican los endpoints y la conexión desde un teléfono.
- **Firebase Authentication y Firestore**. Gestionan el acceso por correo y los perfiles del personal. [Configuración y cuenta administradora inicial](docs/firebase.md)
- **Gemini**. Instala la extensión Django y configura la clave en el servidor. [Extensión Django](integration/django/control360_assistant.py) · [Guía de Gemini](docs/integracion.md#vendia-ia-con-gemini)
- **Firebase Cloud Messaging**. La app sincroniza avisos de Django con WorkManager. Para avisos push opcionales, usa [la guía de Firebase](docs/integracion.md#firebase-cloud-messaging-opcional).
- **Google Maps**. Registra una ubicación comercial en la app. La clave Android para el mapa integrado se configura localmente. [Diseño, fotos y guía de Maps](docs/visual-mapas.md)

## Validación

Ejecuta desde la raíz del repositorio.

```bash
bash gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug
```

En Windows sustituye `bash gradlew` por `gradlew.bat`. El APK de depuración se genera en `app/build/outputs/apk/debug/app-debug.apk`. Los informes JUnit y Lint se guardan en `app/build/reports/`. Para correr pruebas instrumentadas, conecta un dispositivo de pruebas y ejecuta `bash gradlew :app:connectedDebugAndroidTest`.

La [guía de pruebas](docs/pruebas.md) detalla el alcance de las comprobaciones y las capturas que hay que recoger en un teléfono. Gemini y FCM requieren servicios externos configurados para comprobar una respuesta o un envío reales. WorkManager se ejecuta cuando el sistema concede tiempo y conectividad.

## Presentación y entrega

- [Módulos y laboratorios](docs/modulos.md)
- [Guion de exposición y video de 3 a 5 minutos](docs/presentacion.md)
- [Checklist de entrega y capturas](docs/entrega.md)

Para integrar los commits en GitHub, revisa el historial local, publica una rama de trabajo y abre un pull request contra `main`.

```bash
git log --oneline --decorate
git push -u origin HEAD:refs/heads/feature/control360-mobile
```

Los iconos de interfaz se basan en [Material Design Icons](https://github.com/google/material-design-icons) bajo la [licencia Apache 2.0](docs/licenses/Material-Design-Icons.txt). El logotipo de Vendia y las ilustraciones de los módulos se incorporaron para este proyecto.
