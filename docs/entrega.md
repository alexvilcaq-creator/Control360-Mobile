# Checklist de entrega

## Proyecto

- [x] App Android Kotlin sobre el proyecto existente.
- [x] Interfaz en español, Compose, Material 3 y Navigation Compose.
- [x] MVVM, StateFlow, eventos y carga por ciclo de vida.
- [x] Retrofit con cookies de Django y CSRF, Room y DataStore.
- [x] Pedidos, inventario, escáner, asistencia, bandeja y perfil.
- [x] Animaciones, widget Glance, canales y WorkManager.
- [x] Extensiones opcionales para Gemini y Firebase, con configuración separada.
- [x] Guía para ejecutar, probar y publicar la rama.

## Evidencias pendientes en el teléfono

Guarda las capturas en `docs/evidencias/`. Identifica los datos de demostración y utiliza una cuenta de prueba al capturar nombres, pedidos y asistencia.

| Captura o grabación | Qué debe demostrar |
| --- | --- |
| `01-bienvenida.png` | Bienvenida y marca de Control360. |
| `02-panel.png` | Rol, métricas, gráfico y navegación inferior. |
| `03-pedido-antes-despues.mp4` | Confirmación, cambio de estado y animación de historial del Lab 13. |
| `04-inventario-escaner.mp4` | Captura del [código de ejemplo](evidencias/codigo-demo.png), stock y ubicación. |
| `05-asistencia.png` | Solicitud pendiente e historial. |
| `06-widget.png` | Widget Glance agregado a la pantalla de inicio para el Lab 14. |
| `07-notificacion.png` | Aviso de pausa o cambio real en la bandeja. |
| `08-ia.png` | Consulta respondida por Gemini o estado de configuración pendiente. |

## Antes de sustentar

- [ ] Ejecutar pruebas instrumentadas en un teléfono o emulador.
- [ ] Validar login y escrituras con el servidor usado en la sustentación.
- [ ] Configurar Gemini y comprobar el modelo con una pregunta de inventario.
- [ ] Validar un envío FCM si se presentará Firebase.
- [ ] Registrar evidencias y grabar el [video](presentacion.md#guion-de-video--4-minutos).
- [ ] Revisar los commits y abrir el pull request de la rama de trabajo.
