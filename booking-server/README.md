# Servidor central TaxiReserva — cuentas independientes
El Worker valida el token temporal de Google, obtiene la identidad de la cuenta principal directamente de Google y permite crear eventos únicamente en calendarios de los que esa cuenta es propietaria. El identificador del Durable Object deriva de un hash de la cuenta autenticada; cada cuenta tiene su propio almacenamiento SQLite y bloqueo transaccional. No se guardan tokens ni contraseñas, ni se usa un correo global. Dos cuentas distintas pueden reservar la misma hora. Las reservas centrales de una misma cuenta se bloquean incluso si cambia de calendario. La consulta de eventos externos se realiza en el calendario seleccionado.

## Configuración
1. Conecta GitHub al Worker taxireserva-bookings, rama main, directorio raíz booking-server, comando npx wrangler@4 deploy. O usa el workflow Booking server con CLOUDFLARE_API_TOKEN y CLOUDFLARE_ACCOUNT_ID y la opción deploy.
2. No se requieren BOOKING_OWNER ni BOOKING_CALENDAR. Si se desea limitar el uso a un grupo de confianza, configura BOOKING_ALLOWED_ACCOUNTS como secret opcional con los correos autorizados separados por comas. Vacío permite cualquier cuenta Google autenticada con acceso a su propio calendario; vigila cuotas y abuso antes de abrir el servicio al público.
3. Comprueba /health: configured true y mode independent-accounts. En Ajustes > Configurar servidor central introduce el origen HTTPS del Worker propio. Cada usuario conecta su propia cuenta Google y selecciona un calendario propio (no compartido con permiso writer).
4. Si OAuth está en modo pruebas, añade cada Gmail a los usuarios de prueba de Google Auth Platform. Para distribución general completa la publicación y los requisitos de verificación de Google.
5. Mantén pulsado el icono TaxiReserva y selecciona Dictar reserva; revisa y confirma el borrador.

## Alcance y límites
- Todas las escrituras deben pasar por el Worker para garantizar el bloqueo central. Gemini oficial y Calendar pueden escribir directamente si conservan permiso. No se modifican permisos ni eventos existentes automáticamente.
- Las reservas existentes en el calendario seleccionado se consultan antes de insertar. No hay transacción distribuida con Google: escrituras externas pueden competir.
- Las reservas confirmadas mantienen el bloqueo hasta su fin incluso si se editan o borran externamente. Resultados inciertos permanecen pendientes; reintenta con el mismo ID y datos. Aún no hay cancelación central ni liberación administrativa.
- Si el modo anterior de cuenta fija llegó a registrar reservas, sus bloqueos no se migran automáticamente a los espacios individuales. Antes de cambiar una instalación activa, concilia esos registros y confirma que los eventos están en Google Calendar.
- CI prueba reglas de entrada, separación de cuentas, idempotencia, sintaxis y consulta SQL. Falta validar contra un Worker real con dos cuentas.
- La integración nativa de Gemini/OK Google no está habilitada; el acceso directo Android inicia el dictado con confirmación.

## Avisos y conflictos
Las nuevas reservas crean recordatorios popup a 1440, 120 y 30 minutos. La entrega depende de la configuración de notificaciones y sincronización de Google Calendar o del proveedor Android. No se modifican los eventos anteriores. Los conflictos informan el título y horario de los eventos consultados; las nuevas reservas centrales también guardan su título en el Durable Object de su propia cuenta para informar de bloqueos simultáneos. Los registros antiguos sin título pueden mostrar un aviso genérico cuando no se encuentra el evento en Google.
