# Diseño visual, fotos y mapa

## Recursos visuales

Las ilustraciones de la tienda, el acceso, los pedidos, el equipo y el asistente se crearon para Vendia. Las fichas de inventario usan fotografías referenciales de abarrotes, bebidas, limpieza, hogar o paquetería, según la categoría. El arte se guarda en WebP con dimensiones acotadas en `app/src/main/res/drawable-nodpi`. Los iconos de interfaz usan vectores de Material Design Icons con la licencia incluida en este repositorio. [Licencia de Material Design Icons](licenses/Material-Design-Icons.txt)

El panel muestra el volumen de pedidos de los últimos siete días y la distribución por estado a partir de la información recibida del repositorio. Los cambios de estado usan colores, iconos y un indicador de progreso. Inventario separa **Zona**, **Pasillo** y **Estante** en la ficha de cada producto.

## Fotos procedentes de Control360

El serializador de productos del backend inspeccionado entrega el catálogo y las ubicaciones internas de almacén. Las fotos del sitio web se sirven como recursos de su propio frontend. Si en una actualización el serializador incorpora una URL de fotografía, la app admite el campo opcional `photo_url` o `image_url`. [Serializador verificado en el commit 0543e14](https://github.com/alexvilcaq-creator/Control360/blob/0543e14b92587d50c8eee277ddb06719310d0d17/backend/productos/serializers.py)

Coil carga la URL HTTPS que entregue la API y ajusta la decodificación al tamaño de cada miniatura o ficha. Puede resolver rutas relativas desde la base configurada. Las imágenes remotas deben poder leerse por HTTPS desde el teléfono. Se muestra una imagen referencial de categoría si la URL falta o falla.

## Usar el mapa de ubicaciones

1. Abre **Perfil → Mapa del almacén** y toca **Sedes**. Almacén y Administración también pueden abrir el mapa desde **Inicio** o **Inventario**.
2. Pulsa **Agregar ubicación**, elige **Tienda**, **Almacén** o **Sucursal**, y guarda una dirección comercial o un par de coordenadas.
3. Si escribiste una dirección, puedes pulsar **Buscar coordenadas** y seleccionar la coincidencia correcta cuando el dispositivo tenga un servicio de geocodificación disponible. También puedes escribir latitud y longitud manualmente.
4. Selecciona una ficha o un marcador para ver el nombre y la dirección. **Cómo llegar** abre esa ubicación en Google Maps.

Las ubicaciones de este módulo son configuraciones del dispositivo por cuenta y servidor. Puedes editarlas o eliminarlas desde la ficha. La API actual devuelve solamente la zona, el pasillo y el estante del producto, por lo que el mapa empieza vacío. Las ubicaciones con dirección y sin coordenadas se pueden abrir en Google Maps desde la ficha. El mapa integrado muestra marcadores de las ubicaciones que tienen coordenadas.

## Habilitar Maps SDK para Android

1. Habilita **Maps SDK for Android** en tu proyecto de Google Maps Platform.
2. Restringe la clave a **Apps de Android** con el paquete `com.tecsup.control360mobile` y la huella **SHA-1** del certificado que firma la aplicación. Puedes consultar tu huella con `bash gradlew :app:signingReport` en Linux o macOS, o `gradlew.bat :app:signingReport` en Windows. Restringe también la clave a **Maps SDK for Android**.
3. Agrega la propiedad a `local.properties`, que Git ignora. También se admite una propiedad o variable de entorno del mismo nombre.

   ```properties
   CONTROL360_MAPS_API_KEY=tu_clave_android_restringida
   ```

4. Sincroniza Gradle y ejecuta la app en un dispositivo con servicios de Google Play. Las claves de depuración y producción pueden tener huellas distintas. La clave Android se escribe en el manifiesto del APK al compilar, por eso se protege con restricciones de paquete, firma y API.

Con la propiedad vacía, la aplicación compila y permite guardar ubicaciones, consultar sus datos y abrirlas en Google Maps. El mapa integrado se activa cuando hay una clave configurada, servicios de Google Play y al menos una ubicación con coordenadas. La ubicación del teléfono no se utiliza para crear marcadores.

## Comprobación en Android Studio

- Ejecuta en modo demostración y abre la ficha de un producto. La miniatura y la ficha muestran una imagen apropiada y la ubicación de almacén.
- Revisa los pedidos y su recorrido por estados. En el panel, contrasta las cantidades del gráfico con la distribución del listado.
- Abre el mapa antes de guardar ubicaciones. Debe aparecer **Aún no hay ubicaciones**.
- Guarda la dirección comercial de una sede real. Comprueba **Cómo llegar**.
- Con Maps SDK configurado, guarda las coordenadas verificadas y revisa que el marcador, el nombre y la acción de ruta se refieran a esa sede.

## Verificación en la nube

Gradle compiló la aplicación sin una clave de Maps y compiló el código de pruebas instrumentadas. Pasaron las once pruebas JVM, incluida la integración con una instancia desechable de Django por HTTPS. Las pruebas nuevas verificaron URLs de fotos, configuración por dirección y validación de coordenadas. Lint registró cero errores y trece advertencias.

Una clave ficticia de prueba permitió comprobar la generación del manifiesto y la activación del componente. La verificación del mapa dibujado, los marcadores y la geocodificación queda pendiente en un dispositivo Android con una clave válida.

## Inicio animado

La pantalla de inicio muestra el logo sobre azul marino con una animación breve de opacidad y escala. Al terminar, abre el formulario de acceso o recupera la sesión y abre el panel. Puedes volver desde **Acceso** para ver la bienvenida de la app.

Vendia muestra la brújula azul con la caja naranja de la referencia, recreada como un vector para el inicio, la cabecera, el widget y el icono de Android. El texto de la marca procede de `app_name`.

## Probar el mapa del almacén

1. Abre **Perfil → Mapa del almacén**. **Mapa** abre el plano y el buscador en la pestaña **Almacén**. En Ventas, el buscador consulta los productos activos.
2. Toca el bloque de un pasillo y elige el estante si hay varios registrados. El plano resalta la selección en naranja y muestra sus productos. Usa dos dedos para acercar o alejar el plano y arrástralo para recorrerlo. También hay controles de zoom y de restablecimiento.
3. En la demostración busca `BEB-002` y toca **Agua mineral · 625 ml**. Se resalta el estante **B2 · E1** y se muestra su contenido. En una sesión real busca un SKU de tu catálogo.
4. Para ir al plano desde un producto con ubicación, abre su ficha y toca **Ver estante en el mapa**.
5. En un pedido, Almacén y Administración pueden tocar **Ver en el mapa** debajo de un producto. **Compartir lista de preparación** genera un texto con el código del pedido, los productos, las cantidades y sus estantes.

El plano dibujado en Compose conserva las zonas A y B arriba, C y D abajo, y las posiciones de recepción, preparación, despacho y entrada principal de la referencia. En una sesión Firebase, toma los estantes de `ubicaciones` y cruza sus identificadores con el campo `locationId` de `productos`. Los dos bloques de un pasillo muestran sus mismos estantes registrados. Por ejemplo, la zona B y el pasillo `02` corresponden a los bloques B2 y conservan el código de cada estante.

Para añadir un estante, usa **Inventario → Categorías y ubicaciones** y asígnalo al producto. Pulsa **Actualizar** en el plano para cargar el catálogo más reciente. Los pasillos o zonas fuera de A1–D2 aparecen en **Ubicaciones adicionales** y se pueden seleccionar desde esa lista, desde la búsqueda o desde un pedido. Los bloques sin estantes registrados muestran solo la distribución del plano.
