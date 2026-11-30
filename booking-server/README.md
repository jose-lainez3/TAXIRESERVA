# Servidor central TaxiReserva (modo opcional)
El Worker reserva el intervalo en SQLite dentro de un Durable Object antes de crear el evento. Todas las solicitudes al mismo Worker pasan por la misma instancia lógica. La API requiere el token temporal de Google del usuario, verifica la cuenta principal y el calendario fijo autorizado, no registra ni persiste tokens, y guarda únicamente id, intervalo, hash de solicitud y estado. No utiliza un token incrustado en el APK.

## Configuración
1. En Cloudflare crea un API token limitado a Workers Scripts Edit para tu cuenta; habilita workers.dev.
2. En GitHub > Settings > Secrets and variables > Actions del repo privado añade CLOUDFLARE_API_TOKEN, CLOUDFLARE_ACCOUNT_ID, BOOKING_OWNER (Gmail principal) y BOOKING_CALENDAR (ID exacto del calendario, no su nombre). En caso de calendario principal ambos suelen ser el mismo Gmail. No publiques estos valores.
3. Ejecuta Actions > Booking server > Run workflow con deploy activado. Alternativamente, desde booking-server, ejecuta npx wrangler@4 deploy y configura BOOKING_OWNER y BOOKING_CALENDAR mediante wrangler secret put.
4. Comprueba /health: configured debe ser true. Introduce únicamente el origen HTTPS del Worker propio en TaxiReserva > Ajustes > Configurar servidor central. Conecta la misma cuenta y calendario de Google. No hay fallback directo cuando el modo central está configurado.
5. Mantén pulsado el icono TaxiReserva y selecciona Dictar reserva. En launchers compatibles arrastra el acceso a inicio. El dictado abre la interfaz de confirmación; no se guarda automáticamente.

## Alcance y límites
- Para proteger todos los canales, todas las escrituras deben pasar por el Worker. Gemini oficial y Calendar pueden escribir directamente si conservan permiso; desconecta Calendar de Gemini si quieres evitar ese canal. No se modifican permisos ni eventos existentes automáticamente.
- Las reservas existentes en Google se consultan antes de la inserción. Las reservas simultáneas por el Worker se bloquean por transacción. No hay transacción distribuida con Google: escrituras externas pueden competir.
- Las reservas confirmadas mantienen el bloqueo hasta su fin incluso si se editan o borran fuera del servidor. Resultados inciertos permanecen pendientes para evitar duplicados; reintenta con el mismo ID y datos. No hay liberación administrativa automática ni cancelación central en esta fase. No borres datos del Durable Object sin reconciliar con Calendar.
- Las pruebas de CI validan la entrada, huella de idempotencia, sintaxis y consulta SQL; todavía falta probar con un Worker real y una cuenta autorizada.
- Integración nativa Gemini: Google Connected Console requiere una app Play Console vinculada y AAB con AppFunctions; el proyecto APK actual no incluye esa integración ni puede invocarse por voz oficial sin ese registro. El acceso directo Android solo inicia el dictado. Alternativa a evaluar: Connected App MCP remoto con OAuth propio, sin exponer tokens ni secretos al agente. No se ha configurado.
