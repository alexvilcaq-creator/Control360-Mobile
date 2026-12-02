# Módulos y laboratorios

## Flujo de datos

```mermaid
flowchart LR
  Pantalla["Pantalla Compose"] -->|evento| VM["ViewModel"]
  VM -->|StateFlow| Pantalla
  VM --> Repo["Repositorio"]
  Repo --> API["Django por Retrofit"]
  Repo --> Room["Room · copias de lectura"]
  Perfil["Ajustes"] --> Pref["DataStore"]
  Work["WorkManager"] --> API
  Work --> Pref
  Pref --> Widget["Widget Glance"]
```

| Módulo | Diseño |
| --- | --- |
| Sesión | `SessionManager` restaura una cookie persistente consultando Django. Las credenciales se usan solo durante la solicitud de acceso. La navegación operativa se crea para cada sesión. |
| Pedidos | Los filtros y la paginación residen en el ViewModel. La ficha muestra las acciones autorizadas por Django y confirma cada transición. |
| Inventario | El lector ZXing solicita cámara al pulsar **Abrir cámara**. Tanto la captura como el ingreso manual consultan la misma búsqueda por código exacto. |
| Asistencia | El servidor indica si corresponde entrada o salida. Las solicitudes quedan pendientes hasta que administración las revise. |
| Room | Guarda hasta 120 copias recientes por cuenta/rol/servidor y 20 fichas visitadas. Una copia se puede usar durante siete días si hay sesión activa y falla la conexión. Las escrituras quedan a cargo de Django. |
| Avisos | Los cambios se leen del buzón de Django. WorkManager controla la sincronización periódica y las pausas. Las notificaciones de bloqueo reservan los detalles para la vista privada. |
| IA | El cliente prepara un conjunto acotado de identificadores y el servidor reconstruye el contexto con sus permisos. La clave y la llamada al proveedor permanecen en Django. |

## Perfiles en Android

| Perfil | Funciones |
| --- | --- |
| Administración | Consulta todos los pedidos, asigna operarios, ajusta stock, revisa solicitudes de asistencia e incidencias y consulta o anula cobros. |
| Ventas | Consulta sus pedidos y cobros, registra pagos recibidos, confirma entregas, consulta el catálogo activo y solicita su entrada o salida. |
| Almacén | Acepta pedidos pendientes, filtra sus asignados, inicia y confirma la preparación, consulta ubicaciones internas, reporta incidencias y solicita su entrada o salida. |

Para cambiar de perfil en la demo, cierra sesión y elige un rol en **Iniciar sesión → Probar con datos de ejemplo**. Los cambios de prueba se comparten entre los perfiles mientras el proceso sigue en ejecución. Cada perfil ve los registros que le corresponden. En una cuenta real, Django determina qué registros y acciones están disponibles.

## Laboratorio 13 · Animaciones

| API | Lugar para mostrar en el celular |
| --- | --- |
| `AnimatedVisibility` | Selección del perfil de demostración y despliegue del historial de un pedido. |
| `animateColorAsState` | Cambio de color en la etiqueta de estado después de una acción confirmada. |
| `animateDpAsState` | Cambio de radio en el icono de un pedido en preparación. |
| `AnimatedContent` | Transición entre carga, contenido y error al consultar datos. |

## Laboratorio 14 · Widget

Mantén presionada la pantalla de inicio del teléfono, abre la lista de widgets y agrega **Vendia**. El widget muestra pedidos pendientes, alertas de stock y un acceso a la aplicación. Al cerrar sesión presenta el estado de acceso. Si la última actualización supera 30 minutos, el siguiente refresco muestra **Sin datos recientes** hasta validar una nueva lectura.

## Laboratorio Pomodoro · Notificaciones

Desde **Perfil → Ajustes**, elige una pausa de 15, 25 o 45 minutos y pulsa **Programar pausa**. Android puede diferir el aviso. El canal de pausas es independiente de los avisos operativos. Para demostrar los avisos del servidor, habilita el canal, genera un cambio autorizado y comprueba el evento en la sección **Notificaciones**.
