# Control360 Móvil

Aplicación Android de TECSUP para complementar Control360, un sistema de gestión de tienda y almacén. La Etapa 1 prepara la base para desarrollar las funciones de pedidos, inventario y asistencia.

## Ejecutar en Android Studio

1. Abre la raíz del repositorio con una versión de Android Studio compatible con Android Gradle Plugin 9.3.3.
2. Instala **Android SDK Platform 37.0** y **Android SDK Build-Tools 36.0.0** desde SDK Manager.
3. Selecciona un **JDK 25** en la configuración de Gradle y sincroniza el proyecto. El wrapper usa Gradle 9.5.0.
4. Selecciona la configuración de ejecución **app** y un dispositivo Android con API 26 o superior. En un teléfono físico, activa la depuración USB y autoriza la conexión desde el dispositivo. Pulsa **Run** para instalar la app y abrir la pantalla inicial.

Para compilar el APK de depuración y ejecutar las pruebas unitarias desde la raíz, usa:

```bash
bash gradlew :app:assembleDebug :app:testDebugUnitTest
```

En Windows usa `gradlew.bat :app:assembleDebug :app:testDebugUnitTest`. El APK se genera en `app/build/outputs/apk/debug/app-debug.apk` y el informe de JUnit está en `app/build/reports/tests/testDebugUnitTest/index.html`. Para ejecutar las pruebas instrumentadas, conecta un dispositivo o inicia un emulador y ejecuta `bash gradlew :app:connectedDebugAndroidTest`.

## Organización del módulo app

La app usa Kotlin, Jetpack Compose y Material 3. En esta etapa, `MainActivity` instala el tema. `HomeRoute` obtiene el `HomeViewModel` y observa su `StateFlow` mediante `collectAsStateWithLifecycle`. La pantalla recibe el estado como argumento y también se puede previsualizar sin instanciar el ViewModel.

| Paquete bajo `com.tecsup.control360mobile` | Responsabilidad |
| --- | --- |
| `ui.home`, `ui.theme` | Pantalla inicial y tema existentes. Las siguientes pantallas irán en paquetes por función. |
| `viewmodel` | Estado de presentación. Cuando una pantalla incorpore acciones, enviará sus eventos al ViewModel, que actualizará el estado observado por Compose. |
| `domain` | Modelos de negocio y casos de uso cuando una función los necesite. |
| `data` | Repositorios, clientes Retrofit, almacenamiento Room y preferencias DataStore. |
| `navigation` | Grafo y destinos de Navigation Compose. |
| `notifications`, `widget` | Canales, tareas de WorkManager y widget de Glance. |

## Estado del proyecto

La Etapa 1 deja la pantalla inicial y la base MVVM. La navegación, autenticación, panel, pedidos, inventario, asistencia, escáner, notificaciones, widget e IA corresponden a etapas posteriores. Para conectar Control360 se necesita acceso al repositorio web o documentación que permita comprobar endpoints, autenticación, permisos y formatos JSON. La IA usará un servicio seguro del backend con las credenciales del proveedor del lado del servidor.
