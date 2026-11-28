# Guía de pruebas

## Pruebas automatizadas

| Prueba | Cobertura |
| --- | --- |
| `DjangoClientTest` | Secuencia de CSRF y rotación, cookies limitadas a HTTPS y origen, errores de Django y configuración de rutas. |
| `DjangoStagingTest` | Retrofit contra una copia local de Django sobre HTTPS con datos de prueba. Ejercita autenticación, consulta de panel, pedidos y acciones, catálogo, asistencia, avisos y rutas opcionales. |
| `test_mobile_extensions.py` | Permisos y datos visibles, estado sin Gemini, serialización de la petición al proveedor y vinculación FCM. Usa respuestas controladas del proveedor en las pruebas. |
| `DemoNavigationTest` | Prueba instrumentada de bienvenida, navegación a pedidos y estado de IA en demostración. |
| `RoomCacheTest` | Prueba instrumentada de separación por cuenta, actualización de consultas y limpieza de Room. |

El test de integración de Retrofit solo se habilita para un Django desechable en HTTPS en loopback. Prepara el esquema del repositorio web y carga cuentas y pedidos de demostración. Registra las dos extensiones y deja sin configurar la clave de Gemini para comprobar el estado pendiente. Los datos desechables se modifican durante la prueba.

- `CONTROL360_TEST_URL` contiene la base HTTPS de loopback.
- `CONTROL360_TEST_CA` apunta al certificado de confianza del servidor local, usado exclusivamente por el cliente de pruebas.
- `CONTROL360_TEST_LOGINS` apunta a un archivo privado con una línea `usuario:contraseña` por cuenta de demo. Se usan `demo_warehouse` y `demo_admin`.

Con esas variables configuradas ejecuta `bash gradlew :app:testDebugUnitTest`. Para las pruebas instrumentadas usa un equipo de pruebas sin sesión de producción y ejecuta `bash gradlew :app:connectedDebugAndroidTest`. Para las pruebas Python usa el entorno Django con las extensiones registradas, añade `integration/django` al `PYTHONPATH` y ejecuta `python manage.py test test_mobile_extensions` usando las rutas del módulo de prueba.

## Validación en un teléfono

| Pasos | Resultado esperado |
| --- | --- |
| Abre **Explorar demostración** y visita pedidos. | Se muestra el rol Almacén y la app identifica los datos de ejemplo. |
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

La compilación del APK instrumentado comprueba que se pueden empaquetar Compose Test y las pruebas de Room. La ejecución de la interfaz, la cámara, el widget y las notificaciones del sistema requiere un dispositivo Android disponible. El código de ejemplo se decodificó con ZXing en la JVM. Las respuestas de Gemini y el envío de FCM sobre proyectos externos requieren configuración y credenciales de esos proyectos.
