# Exposición de Control360 Móvil

## Guion para la exposición

1. **Problema.** El personal de almacén necesita revisar pedidos y ubicaciones sin volver al equipo de escritorio.
2. **Flujo del operario.** Abre la app, muestra el panel, acepta un pedido y consulta las líneas para preparar los productos.
3. **Flujo de inventario.** Escanea un código y muestra el stock y la ubicación. Enseña la entrada manual cuando la cámara está deshabilitada.
4. **Flujo del personal.** Envía una solicitud de entrada y muestra cómo un administrador puede revisarla.
5. **Arquitectura.** Presenta el diagrama de [módulos](modulos.md). Explica que las acciones suben al ViewModel y que Django autoriza los cambios. Enseña un estado de lectura guardada.
6. **Laboratorios.** Expande el historial para mostrar la animación. Abre el widget desde la pantalla de inicio y muestra el canal de pausas.
7. **IA.** Si el servicio está desplegado, pide un resumen de reposición y compáralo con el catálogo. Si está pendiente, muestra el estado de configuración y la extensión del servidor.

## Guion de video · 4 minutos

| Tiempo | Qué mostrar | Narración breve |
| --- | --- | --- |
| 0:00–0:25 | Bienvenida y acceso | «Control360 Móvil reúne las operaciones de tienda y almacén». Identifica si usas la demostración o un servidor de pruebas. |
| 0:25–0:55 | Panel y gráfico | «El panel trae pedidos pendientes, preparación, productos y alertas según la cuenta». |
| 0:55–1:35 | Pedido, productos e historial | «El operario revisa cantidades y confirma la acción autorizada». Muestra el nuevo estado. |
| 1:35–2:10 | Inventario y cámara | Escanea el código de prueba, muestra la ficha y señala la ubicación. |
| 2:10–2:40 | Asistencia | Muestra turno, solicitud y estado. Si hay tiempo, enseña revisión administrativa. |
| 2:40–3:15 | Widget y notificaciones | Muestra el resumen en la pantalla de inicio y el recordatorio de pausa. |
| 3:15–3:50 | IA y cierre | Compara la respuesta de Gemini con datos de inventario si hay servicio. Indica el estado real si aún falta configurarlo. |
