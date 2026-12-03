# Acceso de Vendia con Firebase

## Preparar el proyecto

1. En **Configuración del proyecto → Tus apps**, comprueba que la app Android tiene el paquete `com.tecsup.control360mobile`. Guarda el archivo descargado en `app/google-services.json` de tu copia local. Gradle activa la configuración de Google Services cuando encuentra ese archivo. Sin él, se puede compilar y entrar a Django o a la demostración.
2. En **Authentication → Método de acceso**, habilita **Correo electrónico/contraseña**.
3. En **Firestore Database**, crea la base de datos **(default)** en modo de producción y elige la región.
4. Desde la raíz del repositorio, revisa `firestore.rules` y publícalo en el proyecto de Vendia. Este despliegue reemplaza las reglas de la base de datos predeterminada. Si el proyecto ya aloja otras aplicaciones, integra primero sus reglas.

```bash
firebase login
firebase deploy --only firestore:rules --project ID_DE_TU_PROYECTO
```

Las reglas permiten que cada cuenta activa lea su perfil `personal/{uid}`. Una cuenta administradora activa puede consultar el directorio y cambiar el nombre, acceso y rol operativo de Ventas o Almacén. El alta de perfiles y la asignación del rol `admin` requieren un operador autorizado. Cada colección operativa aplica permisos por rol y por propietario del registro.

## Registrar al administrador inicial

1. En **Authentication → Usuarios**, crea la cuenta que usarás para administrar. Usa un correo y una contraseña que controles. Copia el **UID** que muestra Firebase Console.
2. En Google Cloud habilita **IAM Service Account Credentials API** y crea una cuenta de servicio con los roles **Firebase Authentication Viewer** y **Cloud Datastore User**. Otorga a tu usuario **Service Account Token Creator** sobre esa cuenta. Así puedes obtener credenciales temporales sin descargar una clave privada.
3. Con Node.js 20 o posterior y Google Cloud CLI, ejecuta estos comandos desde la raíz del repositorio. Sustituye el correo de la cuenta de servicio, el ID de tu proyecto y el UID del paso 1. La contraseña del administrador se introduce únicamente al crear la cuenta y al iniciar sesión.

```bash
gcloud auth application-default login --impersonate-service-account CUENTA_SERVICIO@ID_DE_TU_PROYECTO.iam.gserviceaccount.com
npm ci --prefix firebase
node firebase/bootstrap-admin.mjs ID_DE_TU_PROYECTO UID_DEL_ADMINISTRADOR
```

El script registra el perfil `admin` y el registro de inicialización en una transacción. Ejecutarlo otra vez con el mismo UID comprueba el registro existente. El script rechaza otro UID o un perfil previamente asignado. En Android, inicia sesión con el correo y la contraseña del administrador y abre **Gestionar cuentas**.

## Operaciones en Spark

Actualiza las reglas con `npx.cmd --yes firebase-tools deploy --only firestore:rules --project ID_DE_TU_PROYECTO` antes de usar el nuevo panel en tu entorno. Las colecciones aparecen al crear registros. En Android, abre **Inventario → Categorías y ubicaciones** para registrar las categorías y estantes reales. Luego puedes registrar productos y llevar sus existencias con ajustes que guardan el movimiento y el saldo en la misma transacción.

Desde **Gestionar cuentas** se puede editar el perfil operativo, activar o desactivar el acceso a Vendia y configurar el turno. Las jornadas y sus horas se calculan con el horario de Lima. Una cuenta desactivada pierde autorización de Firestore.

Para vincular una cuenta nueva en Spark, créala en **Authentication → Usuarios**, copia el UID y ejecuta el script con las credenciales temporales de Google Cloud del paso anterior. Usa `seller` para Ventas o `warehouse` para Almacén.

```powershell
npm.cmd ci --prefix firebase
$UidVendia = (Read-Host "UID de la cuenta de personal").Trim()
$NombreVendia = (Read-Host "Nombre visible").Trim()
node .\firebase\link-staff.mjs ID_DE_TU_PROYECTO $UidVendia seller $NombreVendia
```

Las colecciones `productos`, `categorias`, `ubicaciones` y `movimientosStock` respaldan el inventario. `clientes`, `pedidos` y `cobros` respaldan el flujo comercial. `turnos`, `solicitudesAsistencia`, `jornadas`, `incidencias` y `lecturasAvisos` respaldan personal y operaciones. Las alertas en Android se comprueban periódicamente con WorkManager y respetan el permiso de notificaciones.

## Pedidos y stock en Spark

**Ventas → Añadir pedido** reserva cada partida con una transacción que verifica el producto, el precio, el saldo disponible y la clave de solicitud. Almacén ve el pedido cuando se confirmaron todas las partidas. Reintentar la misma solicitud conserva el identificador del pedido.

Si el envío se interrumpe, abre **Pedidos → Reservas pendientes**. Ventas puede reanudar sus propias reservas o devolver las existencias. Administración puede revisar y liberar cualquier reserva pendiente. Las unidades confirmadas en una reserva siguen retenidas hasta completar la operación o liberarlas.

Ventas puede cancelar su pedido pendiente. Administración también puede cancelar antes de confirmar la entrega. Si el pedido está cobrado, administración debe anular el cobro primero. Al cancelar se devuelve cada partida una sola vez y al confirmar la entrega se consume la reserva. Si se interrumpe alguna de estas operaciones, vuelve a abrir el pedido y continúa la acción desde su ficha.

## Importar pedidos existentes

Un operador con las credenciales temporales puede importar un archivo JSON preparado a partir de pedidos reales exportados de Django. El archivo es una lista con los campos `id`, `customerId`, `sellerUid`, `workerUid` (o `null`), `status`, `totalCents`, `createdAt`, `updatedAt`, `items` y `payment`. Las fechas usan ISO 8601 y cada partida contiene `productId` y `quantity`. Asocia antes los identificadores a clientes y productos existentes de Firestore y los UID a perfiles de Ventas y Almacén.

`payment` debe ser `null` si verificaste que el pedido está sin cobrar. Para un cobro activo, incluye `id`, `cashierUid`, `method` (`cash`, `card`, `yape` o `plin`), `cashCents` para efectivo, `reference` y `createdAt`. Usa un identificador distinto para cada cobro. El script conserva el saldo de stock que registraste o migraste y evita sobrescribir pedidos ya importados. Los eventos y cobros históricos anulados de Django siguen en el respaldo.

```powershell
node .\firebase\import-orders.mjs ID_DE_TU_PROYECTO .\pedidos-reales.json
```

El vendedor puede seguir y entregar sus pedidos importados. Almacén puede aceptar los pendientes y preparar sus asignaciones. Administración puede asignar operarios, supervisar y registrar o anular cobros. La cancelación con devolución de stock se habilita para pedidos con una reserva registrada por Vendia en Firestore. Para resolver una cancelación histórica, el operador debe reconciliar los saldos de origen antes de ajustar el inventario.

## Vendia IA con Firebase AI Logic

En **Firebase Console → Firebase AI Logic**, abre `vendia-e9ab7` y pulsa **Comenzar**. Selecciona **Gemini Developer API** y completa la configuración. Comprueba que `app/google-services.json` corresponda al proyecto y al paquete `com.tecsup.control360mobile`. Firebase AI Logic gestiona el acceso a Gemini. El modelo se selecciona por nombre y Android utiliza su configuración de Firebase habitual. [Configuración de Firebase AI Logic](https://firebase.google.com/docs/ai-logic/get-started)

El ejemplo oficial de Firebase para Android usa `gemini-3.5-flash-lite` con Gemini Developer API y salida estructurada. Comprueba en **Google AI Studio → Rate limits** que ese modelo esté habilitado con cuota gratuita para `vendia-e9ab7`. Google también publica `gemini-4-hydrogen` con cuota gratuita en Gemini Developer API. Para usarlo, comprueba además que Firebase AI Logic lo admita en tu proyecto con la API y el SDK de Android que usa Vendia. El catálogo y las cuotas pueden cambiar según proyecto, modelo y región. [Ejemplo Android con salida estructurada](https://github.com/firebase/quickstart-android/blob/master/firebase-ai/app/src/main/java/com/google/firebase/quickstart/ai/feature/text/CourseRecommendationsViewModel.kt) · [Modelos de Firebase AI Logic](https://firebase.google.com/docs/ai-logic/models) · [Precios de Gemini](https://ai.google.dev/gemini-api/docs/pricing) · [Guía de modelos de Google](https://github.com/google-gemini/cookbook)

Si ves cuota para `gemini-3.5-flash-lite`, añade esta línea al `local.properties` de la raíz de Android y vuelve a ejecutar **Run**.

```properties
VENDIA_AI_MODEL=gemini-3.5-flash-lite
```

### App Check en el emulador Pixel 6

1. En **Firebase Console → App Check → Apps**, selecciona la app Android de Vendia. Regístrala para **Play Integrity** con la huella SHA-256 del certificado de la versión que vas a distribuir. Si la publicas con firma de Google Play, usa la huella del certificado de firma de la app. [Proveedor de Play Integrity](https://firebase.google.com/docs/app-check/android/play-integrity-provider)
2. Para probar en el AVD **Pixel 6**, añade `VENDIA_AI_APP_CHECK_DEBUG=true` al mismo `local.properties`. Ejecuta la variante **debug**, inicia sesión con una cuenta de Firebase y abre **Vendia IA**. El proveedor de depuración se instala solo en una compilación debug ejecutada en un emulador Android compatible y con esa opción activada.
3. En **Android Studio → Logcat**, selecciona el Pixel 6 y filtra por `tag:DebugAppCheckProvider`. Copia el token que genera el emulador. También puedes buscarlo desde PowerShell usando la ruta del SDK que muestra Android Studio.

   ```powershell
   $AdbVendia = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
   & $AdbVendia devices
   & $AdbVendia logcat -d -s 'DebugAppCheckProvider:D' '*:S'
   ```

4. En **App Check → Apps → menú de la app Android → Administrar tokens de depuración**, registra el token con un nombre como `Pixel 6 local`. Trátalo como credencial privada. Vuelve a abrir **Vendia IA** y pulsa **Comprobar de nuevo**. [Depuración de App Check en Android](https://firebase.google.com/docs/app-check/android/debug-provider)
5. En **App Check → APIs**, revisa que lleguen solicitudes verificadas y habilita la aplicación obligatoria de App Check para **Firebase AI Logic**. La variante `release` incluye Play Integrity. Retira el token de depuración en Console cuando termine su uso. [App Check para Firebase AI Logic](https://firebase.google.com/docs/ai-logic/app-check)

### Consultas y comprobación con datos reales

Gemini interpreta la pregunta, propone consultas estructuradas y ordena la respuesta. Kotlin ejecuta las lecturas autorizadas, calcula las cifras y construye los enlaces a pedidos, productos y estantes. Los seguimientos reutilizan los últimos criterios válidos y consultan Firestore de nuevo. Las fechas se interpretan en **America/Lima**. Los períodos de pedidos, incidencias y cobros se basan en sus fechas de registro. Los estados y saldos muestran la situación actual.

| Puesto | Consultas |
| --- | --- |
| Administración | Inventario, reposición y ubicación, pedidos, cobros, personal, asistencia, turnos e incidencias |
| Ventas | Catálogo activo, precios, saldos autorizados, ubicaciones de productos y sus propios pedidos y cobros |
| Almacén | Catálogo activo, existencias, ubicaciones, pedidos asignados y cantidades por preparar |

1. Entra con Administración y pregunta «¿Qué productos debería reponer?». Comprueba el stock disponible, el reservado y el mínimo en Inventario. Pregunta después «¿Y dónde están ubicados?» y abre uno de los estantes desde la respuesta. Si el estante carece de ubicación registrada, Vendia lo indica.
2. Pregunta «¿Cómo van los pedidos y los cobros de hoy?». Compara los estados en Pedidos y el importe vigente en Cobros. Pregunta por las incidencias de la semana y compara el resultado con sus registros.
3. Entra con Ventas, consulta tus pedidos y prueba una solicitud de incidencias del personal. Entra con Almacén y pregunta por los productos de tus pedidos en preparación. Verifica que cada cuenta vea sus datos autorizados.
4. Repite una pregunta después de un cambio autorizado en Firestore y comprueba que la nueva respuesta refleje el cambio. Haz una pregunta por un SKU inexistente y verifica el mensaje de ausencia de registros. En el emulador puedes desactivar Internet temporalmente para comprobar el mensaje de conexión y reintentar al restaurarla.

Cada pregunta respondida con datos puede usar dos solicitudes a Gemini. Si falla la organización final, Vendia muestra los resultados que ya verificó y avisa del fallo. Si Gemini no puede interpretar la pregunta por red, cuota o configuración, Vendia muestra el error correspondiente. Firebase Emulator Suite permite comprobar Auth, Firestore y sus reglas. La respuesta real de Gemini y App Check se comprueban con el proyecto configurado y su cuota efectiva. [Límites de uso de Gemini](https://ai.google.dev/gemini-api/docs/rate-limits)

### Comprobar Gemini de extremo a extremo en el Pixel 6

Con App Check verificado, inicia sesión en `vendia-e9ab7` desde Android Studio y elige el SKU de un producto activo ubicado en el almacén. En PowerShell, desde la raíz del repositorio, ejecuta la prueba de solo lectura. Usa el serial que aparece en `adb devices`, el SKU real y el rol de la sesión activa.

```powershell
.\gradlew.bat :app:assembleDebugAndroidTest
$AdbVendia = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $AdbVendia devices
$PixelVendia = Read-Host 'Serial del Pixel 6'
$SkuVendia = Read-Host 'SKU de un producto con estante'
$RolVendia = Read-Host 'Rol de la sesión activa (admin, seller o warehouse)'
& $AdbVendia -s $PixelVendia install -r -t .\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
& $AdbVendia -s $PixelVendia shell am instrument -w -e class com.tecsup.control360mobile.AssistantLiveTest -e vendiaLiveRole $RolVendia -e vendiaLiveSku $SkuVendia com.tecsup.control360mobile.test/androidx.test.runner.AndroidJUnitRunner
```

`OK (1 test)` confirma que el modelo configurado respondió a una pregunta libre y a su seguimiento, que el stock y el estante coinciden con Firestore y que el enlace abre el estante correcto. La prueba usa la sesión activa y puede consumir hasta cuatro solicitudes de Gemini. Repite tras iniciar sesión con cada rol para validar las tres cuentas. Consulta **Google AI Studio → Rate limits** en `vendia-e9ab7` para contrastar el modelo y su cuota, y **App Check → APIs → Firebase AI Logic** para confirmar las solicitudes verificadas.

## Operaciones pendientes de un servicio privilegiado

El alta y los cambios de correo o contraseña de Firebase Authentication desde la app requieren el Admin SDK en un servicio autorizado. En Spark, crea o actualiza la cuenta en Firebase Console y vincula el perfil con el procedimiento de esta guía. La creación, preparación y cancelación de pedidos nuevos pueden operar en Spark mediante transacciones vinculadas por partida. [Límites de reglas de Firestore](https://firebase.google.com/docs/firestore/security/rules-conditions#access_call_limits)

Con la app Android registrada en Firebase, el acceso de Vendia usa Firebase Authentication. Para practicar con datos separados, abre **Probar con datos de ejemplo**.

## Probar los permisos de forma local

Con Firebase CLI, Java y Node.js instalados, inicia Auth y Firestore en un proyecto de emulación.

```bash
npm ci --prefix firebase
firebase emulators:start --only auth,firestore --project demo-vendia
```

Ejecuta la comprobación en otra terminal PowerShell. Utiliza cuentas temporales de los emuladores y valida el registro inicial, los permisos de lectura, el bloqueo de escrituras y la pérdida de acceso de una cuenta desactivada.

```powershell
$env:FIREBASE_AUTH_EMULATOR_HOST = "127.0.0.1:9099"
$env:FIRESTORE_EMULATOR_HOST = "127.0.0.1:8180"
npm --prefix firebase test
```

[Precios y planes de Firebase](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans) · [Configuración de Cloud Functions](https://firebase.google.com/docs/functions/get-started) · [Credenciales temporales de Google Cloud](https://cloud.google.com/docs/authentication/set-up-adc-local-dev-environment)
