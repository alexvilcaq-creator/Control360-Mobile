# Integración con Control360

## Servidor Control360

Se revisó el repositorio web [Control360](https://github.com/alexvilcaq-creator/Control360) en el commit `0543e14`. El backend usa Django REST Framework, paginación por número de página, cookies de sesión y CSRF. La app pide el token CSRF inicial antes del login y toma el token rotado del resultado. Los permisos provienen de Django y del campo `actions` de cada pedido.

| Función | Rutas existentes bajo `api/v1/` |
| --- | --- |
| Acceso | `auth/csrf/`, `auth/login/`, `auth/me/`, `auth/logout/` |
| Panel | `dashboard/` |
| Pedidos | `orders/`, `orders/{id}/`, `orders/{id}/transition/`, `workers/` para asignación. Almacén usa `orders/?mine=true` para sus asignados. |
| Cobros | `payments/`, `orders/{id}/payment/`, `payments/{id}/void/`. Registran pagos recibidos en el sistema. |
| Inventario | `categories/`, `products/`, `products/{id}/`, `products/scan/?code=…`, `products/{id}/movements/` |
| Incidencias | `incidents/` para consultar y reportar, `incidents/{id}/review/` para revisar desde Administración. |
| Asistencia | `attendance/state/`, `attendance/punch/`, `attendance/`, `attendance-requests/`, `attendance-requests/{id}/decide/` |
| Avisos | `notifications/`, `notifications/{id}/read/`, `notifications/read-all/` |

1. Instala y configura Django y MySQL según el README del proyecto web. Usa cuentas y datos de prueba para la demostración.
2. Sirve el backend con HTTPS desde un origen accesible para el teléfono. Usa un certificado válido para ese nombre y de confianza para Android. En una red local, el teléfono y el equipo deben poder comunicarse. En un teléfono, `localhost` apunta al propio teléfono. En el emulador estándar, `10.0.2.2` apunta al equipo anfitrión, y el certificado debe corresponder al nombre o IP elegidos.
3. Configura `DJANGO_ALLOWED_HOSTS` con el nombre del servidor. Si el TLS termina en un proxy inverso, conserva el encabezado `Host` y configura Django para reconocer HTTPS únicamente desde ese proxy de confianza. Conserva las cookies seguras.
4. En la app abre **Iniciar sesión → Configurar servidor**. Escribe la base HTTPS —por ejemplo `https://control360.tuempresa.com/`— sin agregar `api/v1/`. Si el despliegue usa un prefijo, inclúyelo en la base.
5. Inicia sesión con un usuario real del sistema. Para solicitar entrada y salida, la cuenta de ventas o almacén necesita un trabajador vinculado con turno asignado.

Los endpoints que cambian datos se confirman antes de llamar a Django. Una respuesta de conflicto indica que hay que recargar el dato. Cuando falla la red después de iniciar una escritura, consulta la ficha o el historial antes de repetirla, porque el servidor pudo haberla recibido.

## Control360 IA con Gemini

El backend web revisado admite las operaciones anteriores. Para IA instala la extensión proporcionada en este repositorio.

1. Copia [control360_assistant.py](../integration/django/control360_assistant.py) a `backend/config/` en el servidor Control360. Añade el import y registra esta vista en `backend/config/urls.py`.

   ```python
   from config.control360_assistant import assistant

   urlpatterns += [path("api/v1/mobile/assistant/", assistant)]
   ```

2. Configura `CONTROL360_GEMINI_KEY` como secreto del proceso Django. El modelo predeterminado es `gemini-2.5-flash`. Si tu proyecto de Gemini utiliza otro modelo compatible, configura `CONTROL360_GEMINI_MODEL`. Permite que Django alcance `generativelanguage.googleapis.com` por HTTPS.
3. En la app inicia sesión y entra a **Perfil → Ajustes → Control360 IA**. Guarda `api/v1/mobile/assistant/` o la ruta relativa que hayas registrado. El cliente usa el mismo origen y las mismas cookies de Django.
4. Pregunta qué productos necesitan reposición y compara la respuesta con la sección **Inventario → Stock bajo**. El servicio devuelve el nombre del modelo y la respuesta del proveedor.

La extensión autentica la sesión, limita la frecuencia de consultas y reconstruye el contexto con datos que el rol puede consultar. El contexto de pedidos contiene códigos, estados y fechas. El de inventario contiene existencias, mínimos y SKU. Los nombres de clientes y los datos de asistencia quedan fuera. El chat es informativo y sus mensajes duran lo que dure la pantalla en memoria. La extensión devuelve HTTP 424 si falta la configuración de Gemini.

## Firebase Cloud Messaging opcional

Los avisos comunes se obtienen de `notifications/` mediante WorkManager, con una primera consulta que establece el punto de partida. FCM permite despertar la sincronización antes del siguiente ciclo. Solo se envían señales sin datos del negocio.

1. Registra el paquete `com.tecsup.control360mobile` en tu proyecto Firebase y coloca `google-services.json` en `app/`. El plugin de Google Services se activa si el archivo existe y Git ignora el archivo.
2. Copia [control360_push.py](../integration/django/control360_push.py) a `backend/config/`. Registra la ruta en Django.

   ```python
   from config.control360_push import device

   urlpatterns += [path("api/v1/mobile/device/", device)]
   ```

3. Configura un caché compartido y privado en Django para conservar la vinculación entre procesos. La extensión retiene una instalación vinculada por cuenta durante 14 días y renueva la vinculación cuando sincroniza.
4. Instala Firebase Admin SDK en el servidor y provisiona Application Default Credentials del proyecto autorizado. Guarda la identidad del servidor en su gestor de secretos. Configura la entrega desde los eventos de Django con `send_sync(user_id)` en una tarea del backend, después de confirmar el evento en base de datos. La función envía exclusivamente `{"type": "control360_sync"}` por FCM.
5. En un teléfono con Google Play Services, habilita **Avisos operativos** en **Perfil → Ajustes**. Abre **Configurar Firebase**, escribe `api/v1/mobile/device/` y pulsa **Vincular dispositivo**. Genera un evento real en Django para esa cuenta y comprueba que el teléfono refresca la bandeja.

Al recibir una señal, la app consulta Django con la sesión activa antes de publicar un aviso. Si el backend de push todavía no está desplegado, la bandeja y la consulta periódica de Django conservan su funcionamiento.
