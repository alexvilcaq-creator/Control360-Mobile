# Guía de pruebas

## Pruebas automatizadas

| Prueba | Cobertura |
| --- | --- |
| `DjangoClientTest` | Secuencia de CSRF y rotación, cookies limitadas a HTTPS y origen, errores de Django y configuración de rutas. |
| `DjangoStagingTest` | Retrofit contra una copia local de Django sobre HTTPS con datos de prueba. Ejercita autenticación, consulta de panel, pedidos y acciones, catálogo, asistencia, avisos y rutas opcionales. |
| `test_mobile_extensions.py` | Permisos y datos visibles, estado sin Gemini, serialización de la petición al proveedor y vinculación FCM. Usa respuestas controladas del proveedor en las pruebas. |
| `DemoNavigationTest` | Pruebas instrumentadas de los tres perfiles, pedidos asignados, reporte de incidencia, registro de cobro y permisos de administración. |
| `RoomCacheTest` | Prueba instrumentada de separación por cuenta, actualización de consultas y limpieza de Room. |

El test de integración de Retrofit solo se habilita para un Django desechable en HTTPS en loopback. Prepara el esquema del repositorio web y carga cuentas y pedidos de demostración. Registra las dos extensiones y deja sin configurar la clave de Gemini para comprobar el estado pendiente. Los datos desechables se modifican durante la prueba. Restablece la base de demostración antes de repetir el escenario completo.

- `CONTROL360_TEST_URL` contiene la base HTTPS de loopback.
- `CONTROL360_TEST_CA` apunta al certificado de confianza del servidor local, usado exclusivamente por el cliente de pruebas.
- `CONTROL360_TEST_LOGINS` apunta a un archivo privado con una línea `usuario:contraseña` por cuenta de demo. Se usan `demo_warehouse`, `demo_seller` y `demo_admin`. Prepara un pedido sin cobro a nombre de `demo_seller` y pedidos de otra cuenta para verificar los permisos.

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
| Abre **Explorar demostración** y visita pedidos. | Se muestra el rol Almacén y la app identifica los datos de ejemplo. |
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
| Prueba IA sin ruta y después con Gemini desplegado. | Se muestra **Configuración pendiente** en el primer caso. La segunda prueba requiere una respuesta real del proveedor. |
| Con Firebase configurado, genera un evento de prueba desde el backend. | El aviso coincide con la bandeja de Django de la cuenta activa. |

## Alcance de la verificación en la nube

Verificación realizada en la nube con JDK 25 y SDK 37.

- Gradle compiló el APK de depuración y el APK instrumentado. La firma del APK principal pasó la verificación.
- Pasaron las seis pruebas JVM. La prueba con Django por HTTPS verificó login, restauración, roles, aceptación de un pedido, ajuste de stock, búsqueda por código, solicitud y aprobación de asistencia, notificaciones y cierre de sesión.
- Pasaron las cuatro pruebas Django de las extensiones. El cliente recibió el estado pendiente de Gemini y verificó el registro y revocación de un dispositivo de prueba. Se usó una respuesta controlada para comprobar el procesamiento del proveedor.
- Lint terminó con cero errores y diez advertencias. Se verificó también que el plugin de Google Services procesa una configuración de prueba. El APK de entrega se compiló después de retirar ese archivo.
- ZXing decodificó el EAN-13 de demostración en la JVM.

Las pruebas instrumentadas, la cámara, el widget y las notificaciones del sistema requieren un dispositivo Android disponible. En la nube, ADB no pudo arrancar porque su directorio de usuario era de solo lectura y no había un teléfono conectado. La validación de Gemini y la entrega FCM requieren un proyecto externo configurado y autorizado.
