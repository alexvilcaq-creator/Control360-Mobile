# Integración con Control360

## Servidor Control360

Se revisó el repositorio web [Control360](https://github.com/alexvilcaq-creator/Control360) en el commit `0543e14`. El backend usa Django REST Framework, paginación por número de página, cookies de sesión y CSRF. La app pide el token CSRF inicial antes del login y toma el token rotado del resultado. Los permisos provienen de Django y del campo `actions` de cada pedido.

| Función | Rutas existentes bajo `api/v1/` |
| --- | --- |
| Acceso | `auth/csrf/`, `auth/login/`, `auth/me/`, `auth/logout/` |
| Panel | `dashboard/` |
| Pedidos | `GET/POST orders/`, `orders/{id}/`, `orders/{id}/transition/` y `customers/` para elegir el cliente. Almacén usa `orders/?mine=true` para sus pedidos asignados. |
| Personal | `workers/`, `workers/{id}/`, `accounts/` y `accounts/{id}/`, exclusivos de Administración. Django protege el rol propio y los roles con ficha laboral asociada. |
| Reportes | `reports/?start=AAAA-MM-DD&end=AAAA-MM-DD`, exclusivo de Administración. |
| Cobros | `payments/`, `orders/{id}/payment/`, `payments/{id}/void/`. Registran pagos recibidos en el sistema. |
| Inventario | `categories/`, `products/`, `products/{id}/`, `products/scan/?code=…`, `products/{id}/movements/` |
| Incidencias | `incidents/` para consultar y reportar, `incidents/{id}/review/` para revisar desde Administración. |
| Asistencia | `attendance/state/`, `attendance/punch/`, `attendance/`, `attendance-requests/`, `attendance-requests/{id}/decide/` |
| Avisos | `notifications/`, `notifications/{id}/read/`, `notifications/read-all/` |

1. Instala y configura Django y MySQL según el README del proyecto web. Usa cuentas y datos de prueba para la demostración.
2. Sirve el backend con HTTPS desde un origen accesible para el teléfono. Usa un certificado válido para ese nombre y de confianza para Android. En una red local, el teléfono y el equipo deben poder comunicarse. En un teléfono, `localhost` apunta al propio teléfono. En el emulador estándar, `10.0.2.2` apunta al equipo anfitrión, y el certificado debe corresponder al nombre o IP elegidos.
3. Configura `DJANGO_ALLOWED_HOSTS` con el nombre del servidor. Si el TLS termina en un proxy inverso, conserva el encabezado `Host` y configura Django para reconocer HTTPS únicamente desde ese proxy de confianza. Conserva las cookies seguras.
4. En **Iniciar sesión**, pulsa **Configurar servidor**. Escribe la base HTTPS —por ejemplo `https://control360.tuempresa.com/`— sin agregar `api/v1/`. Si el despliegue usa un prefijo, inclúyelo en la base. **Verificar y conectar** consulta `auth/csrf/` antes de guardar y vuelve al inicio de sesión cuando Django responde.
5. Inicia sesión con un usuario real del sistema. Desde **Administración → Gestionar cuentas** puedes crear accesos de Ventas y Almacén, editar datos y activar o desactivar cuentas. En **Vincular cuenta** puedes crear la ficha laboral. Para solicitar entrada y salida, la cuenta de ventas o almacén necesita un trabajador vinculado con turno asignado.

En Vendia, solo el perfil de Ventas puede usar **Añadir pedido**. Django reserva el stock y guarda el pedido pendiente cuando recibe `POST orders/`. Usa la clave de solicitud para reconocer reintentos del mismo cliente y las mismas cantidades. La cola de Almacén y los estados de Ventas y Administración se consultan en el mismo servidor. Cuando Django devuelve un conflicto, actualiza la pantalla antes de continuar.

## Vendia IA con Gemini

El backend web revisado admite las operaciones anteriores. Para IA instala la extensión proporcionada en este repositorio.

1. Copia [control360_assistant.py](../integration/django/control360_assistant.py) a `backend/config/` en el servidor Control360. Añade el import y registra esta vista en `backend/config/urls.py`.

   ```python
   from config.control360_assistant import assistant

   urlpatterns += [path("api/v1/mobile/assistant/", assistant)]
   ```

2. Guarda la clave como secreto `CONTROL360_GEMINI_KEY` en el servicio que ejecuta Django. En una instalación local, añade la variable al archivo privado `.env` en la raíz del proyecto web `Control360`, junto a `backend`. Sustituye el marcador del ejemplo por una clave nueva y reinicia Django. Si la clave se compartió por chat o se publicó, revócala en Google AI Studio. [Claves de Gemini](https://aistudio.google.com/api-keys)

   ```dotenv
   CONTROL360_GEMINI_KEY=REEMPLAZA_CON_TU_CLAVE_NUEVA
   ```

3. Permite que Django alcance `generativelanguage.googleapis.com` por HTTPS. El modelo predeterminado es `gemini-2.5-flash`. Puedes elegir otro modelo que admita `generateContent` mediante `CONTROL360_GEMINI_MODEL`.
4. Inicia sesión en Vendia con una cuenta de Django y abre **Vendia IA**. La app usa `api/v1/mobile/assistant/` y la misma sesión de Django. Si registraste otra ruta, guárdala en **Perfil → Ajustes → Vendia IA**.
5. Pregunta qué productos necesitan reposición y compara la respuesta con la sección **Inventario → Stock bajo**. El servicio devuelve el nombre del modelo y la respuesta del proveedor.

La extensión autentica la sesión, limita la frecuencia de consultas y reconstruye el contexto con datos que el rol puede consultar. El contexto de pedidos contiene códigos, estados y fechas. El de inventario contiene existencias, mínimos y SKU. Los nombres de clientes y los datos de asistencia quedan fuera. El chat es informativo y sus mensajes duran lo que dure la pantalla en memoria. Al abrir Vendia IA, la app consulta la ruta autenticada para verificar su configuración. Si falta la ruta o la clave, muestra el paso pendiente y permite volver a comprobarlo. La comprobación de estado no envía preguntas a Gemini. El asistente necesita una sesión de Django y la extensión desplegada para recibir una respuesta de Gemini.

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
