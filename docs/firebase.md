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

Las reglas permiten que cada cuenta activa lea su perfil `personal/{uid}`. Una cuenta administradora activa puede leer el directorio. Todas las escrituras desde Android se rechazan, incluso con una sesión de administración. Una cuenta creada en Authentication adquiere acceso a Vendia solo cuando un operador autorizado registra su perfil activo.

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

## Punto de pausa para Cloud Functions

**Gestionar cuentas** consulta el directorio. Para crear, editar y desactivar vendedores y trabajadores desde Android hace falta un servicio que verifique la sesión, compruebe el perfil activo del administrador y use el Admin SDK para administrar Authentication y Firestore. Ese servicio preservará la sesión del administrador. La app seguirá sin permisos de escritura directa sobre los perfiles.

Para desplegar **Cloud Functions for Firebase**, primero revisa **Uso y facturación → Modificar plan → Blaze** en tu proyecto. Confirma que deseas continuar con Cloud Functions y la región que quieres usar. El desarrollo local con Emulator Suite puede hacerse antes de habilitar Blaze. El alta, la edición y la desactivación desde la app quedan pendientes de esta etapa.

Durante la migración, abre **Usar servidor Django** en el formulario de acceso para trabajar con pedidos, inventario, asistencia, mapas y Vendia IA. Para practicar con datos separados, abre **Probar con datos de ejemplo**.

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
