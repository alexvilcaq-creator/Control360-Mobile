# Guía de pruebas

## Pruebas automatizadas

| Prueba | Cobertura |
| --- | --- |
| `DjangoClientTest` | Secuencia de CSRF y rotación, cookies limitadas a HTTPS y origen, errores de Django y configuración de rutas. |
| `DjangoStagingTest` | Retrofit contra una copia local de Django sobre HTTPS con datos de prueba. Ejercita autenticación, consulta de panel, pedidos y acciones, catálogo, asistencia, avisos y rutas opcionales. |
| `test_mobile_extensions.py` | Permisos y datos visibles, estado sin Gemini, serialización de la petición al proveedor y vinculación FCM. Usa respuestas controladas del proveedor en las pruebas. |
| `DemoNavigationTest` | Pruebas instrumentadas de los tres perfiles, pedidos asignados, reporte de incidencia, registro de cobro y permisos de administración. |
| `SessionRestoreTest` | Recuperación del acceso cuando un servidor deja la conexión pendiente. Comprueba que la sesión guardada se pueda reintentar. |
| `RoomCacheTest` | Prueba instrumentada de separación por cuenta, actualización de consultas y limpieza de Room. |

El test de integración de Retrofit solo se habilita para un Django desechable en HTTPS en loopback. Prepara el esquema del repositorio web y carga cuentas y pedidos de demostración. Registra las dos extensiones y deja sin configurar la clave de Gemini para comprobar el estado pendiente. Los datos desechables se modifican durante la prueba. Restablece la base de demostración antes de repetir el escenario completo.

- `CONTROL360_TEST_URL` contiene la base HTTPS de loopback.
- `CONTROL360_TEST_CA` apunta al certificado de confianza del servidor local, usado exclusivamente por el cliente de pruebas.
- `CONTROL360_TEST_LOGINS` apunta a un archivo privado con una línea `usuario:contraseña` por cuenta de demo. Se usan `demo_warehouse`, `demo_seller` y `demo_admin`. Prepara clientes, productos con stock y ubicación, y pedidos de otra cuenta. La prueba registra su propio pedido para `demo_seller`.

Con esas variables configuradas ejecuta `bash gradlew :app:testDebugUnitTest`. Para las pruebas instrumentadas usa un equipo de pruebas sin sesión de producción y ejecuta `bash gradlew :app:connectedDebugAndroidTest`. Para las pruebas Python añade `integration/django` al `PYTHONPATH` de la misma instalación de Django. Usa un módulo de URLs de pruebas que conserve las rutas de Django y cargue las extensiones directamente desde esa carpeta. Registra estas rutas bajo `ROOT_URLCONF` del entorno de pruebas.

```python
from django.urls import path
from config.urls import urlpatterns as backend_patterns
from control360_assistant import assistant
from control360_push import device

urlpatterns = [
    *backend_patterns,
    path("api/v1/mobile/assistant/", assistant),
    path("api/v1/mobile/device/", device),
]
```

Ejecuta `python manage.py test test_mobile_extensions` desde el backend desechable.

## Validación en un teléfono

| Pasos | Resultado esperado |
| --- | --- |
| Pulsa **Run** con la sesión cerrada. | Vendia abre **Iniciar sesión** con los campos **Usuario o correo** y **Contraseña**. |
| Abre **Probar con datos de ejemplo** y elige **Almacén**. | Se abre su panel con la cola de preparación y el plano. |
| Elige **Vendedor** en la demo. Abre **Ventas → Añadir pedido**, elige o registra un cliente de ejemplo y agrega un producto por SKU. | El botón de Ventas sigue visible al desplazar la lista. Al enviar el pedido aparece su código. Puedes abrir la ficha y encontrar el pedido en **Preparación** al cambiar a Almacén. |
| Entra en **Preparación → Mis asignados**. Reporta una incidencia desde la ficha de un producto. | Aparecen los pedidos asignados a tu cuenta y el reporte se muestra en **Mis incidencias**. |
| Elige Ventas en **Probar con datos de ejemplo**. Abre `PED-1080` y registra un cobro de ejemplo. | Puedes confirmar la entrega y consultar el pago en **Cobros**. |
| Cambia a Administración y abre **Historial de cobros** o **Revisar incidencias**. | Puedes anular un cobro con motivo o revisar el reporte de Almacén. |
| Abre `PED-1084`, expande **Historial**, acepta el pedido y confirma. | Cambia a **Aceptado** y aparece el evento del nuevo estado. |
| Filtra **Stock bajo**, abre un producto y consulta su ubicación. | Se muestran stock, mínimo, ubicación y categoría. |
| En **Escanear código**, prueba el [EAN-13 de ejemplo](evidencias/codigo-demo.png) y después el SKU manual `ABA-001`. | Aparece el mismo producto. Si deniegas la cámara, la entrada manual sigue disponible. |
| Solicita entrada en demo, sal y elige Administración en **Probar con datos de ejemplo**. | La solicitud aparece como pendiente y administración puede revisarla. |
| Agrega el widget y visita el panel. Luego cierra la sesión. | El resumen se actualiza y el widget vuelve al estado de acceso. |
| Permite avisos, programa una pausa, después cancélala. Repite y espera el tiempo programado. | La pausa aparece como activa mientras está programada y avisa por el canal de pausas. |
| En una sesión real, abre un pedido o producto y corta la conexión. Vuelve a abrir la misma ficha. | Se distingue la copia de lectura y quedan deshabilitadas las acciones. |
| Con una cuenta de Django, abre IA en un servidor sin la extensión, en uno con la extensión y sin clave, y finalmente con Gemini configurado. | La app distingue la ruta ausente y la configuración pendiente. Con Gemini configurado, busca **¿Qué productos tienen poco stock y necesitan reposición?** en **Inventario** y compara los SKU y las cantidades con **Stock bajo**. |
| Con Firebase configurado, genera un evento de prueba desde el backend. | El aviso coincide con la bandeja de Django de la cuenta activa. |

## Flujo entre cuentas de Django

1. Con una cuenta de **Ventas**, pulsa **Añadir pedido** en **Inicio** o **Ventas**. Elige un cliente existente o regístralo con nombre y documento. Busca por nombre o SKU, agrega un producto con existencias y confirma **Enviar al almacén**. Pulsa **Ver pedido** para abrir la ficha con el código y el estado **Pendiente**.
2. Con una cuenta de **Almacén** vinculada a un trabajador activo, abre **Preparación** y busca ese código. Acepta el pedido, búscalo en **Mis asignados** y abre una línea en el plano del almacén. Confirma **Iniciar preparación** y **Marcar como listo**.
3. Vuelve a **Mis pedidos** en Ventas y a **Pedidos** en Administración. Actualiza la ficha y comprueba que el mismo pedido figura como **Listo**.
4. Con **Administración**, registra y edita un producto en **Inventario**, crea y edita una cuenta de Ventas o Almacén en **Gestionar cuentas** y abre **Reportes** para consultar tardanzas y alertas de stock. Django solo permite cambiar los roles de cuentas editables sin ficha laboral.

## Alcance de la verificación en la nube

- Gradle compiló los APK de depuración e instrumentación con JDK 25 y Android SDK 37. Lint terminó sin errores.
- Las 15 pruebas JVM incluyeron Retrofit contra Django local por HTTPS. Se verificó la creación del pedido, el reintento con una sola reserva de stock, el registro de clientes, la creación y desactivación de cuentas, la notificación en la bandeja de Almacén, las transiciones y la visibilidad del mismo estado para los tres roles.
- Pasaron 33 pruebas de Django con MySQL 8.4, incluidas las de concurrencia y las que comprueban el contexto de reposición enviado a Gemini. Las pruebas del proveedor usan respuestas controladas.
- Las vistas previas de Compose verificaron el nuevo inicio y la pantalla de conexión. La ejecución de la suite instrumentada, la entrega de avisos push y una respuesta de Gemini con una clave real requieren sus respectivos dispositivos y servicios.
