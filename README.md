# TAXIRESERVA

Aplicación Android independiente de Taxi Surf City. Android 8+, Java 17, calendario nativo. No requiere Android Studio ni altera TaxiCMS.

## Interfaz
Dashboard oscuro con resumen del día, asistente Gemini y próximos tres viajes. Navegación fija: Inicio, Agenda, IA, Viajes y Ajustes. La agenda muestra todos los eventos del calendario elegido; el dashboard y Viajes reconocen títulos de viaje, taxi, traslado, tour, transporte o rutas con flecha. Los pendientes son viajes de hoy cuyo fin aún no ha pasado, y los ingresos previstos son la suma de tarifas indicadas en sus descripciones; no representan cobros reales. Sin calendario autorizado se muestran guiones, no datos ficticios.

## Dictado y sincronización
El botón principal dicta y prepara un borrador con un intérprete local sin clave API. Reconoce rutas desde/hacia, hoy/mañana/pasado mañana, fechas numéricas, horas de 24 horas o con AM/PM explícito, pasajeros y tarifas numéricas; las horas ambiguas y campos faltantes requieren confirmación. La duración inicial de una hora es editable. Se conserva el texto dictado en notas. El conductor puede asignarse opcionalmente en el formulario. Gemini API continúa disponible como alternativa. Se escuchan cambios del proveedor local mientras la aplicación está abierta y se vuelve a leer cada 30 segundos; el botón Sincronizar solicita una sincronización al proveedor Android de la cuenta seleccionada. La llegada de eventos remotos depende de Google/Android y de que la cuenta sincronice. En Android moderno, getIsSyncable puede devolver un estado negativo por restricciones de acceso a la cuenta; la app no lo interpreta como prueba de que Google no sincroniza. Una llamada a requestSync sin excepción tampoco confirma que Google procesó la solicitud. La agenda muestra los eventos de los calendarios visibles o del seleccionado, y los viajes se reconocen por prefijos de transporte o flecha de ruta. La última lectura local no equivale a confirmación de sincronización remota.

## Selector de calendario
Desde Inicio, Agenda, Nuevo viaje o Ajustes pulsa Seleccionar / cambiar calendario. La lista indica el nombre, cuenta y tipo del calendario, prioriza Google Calendar y distingue calendarios locales o no sincronizados. Confirma tu elección; se conserva entre reinicios. Elegir un calendario filtra la agenda y el resumen a ese calendario por defecto; puedes activar Mostrar todos los calendarios visibles en Agenda. No se elige otro calendario de forma silenciosa si el anterior desaparece. No se trasladan, eliminan ni duplican reservas existentes. Los calendarios de Google se sincronizan a través de Android, no mediante OAuth directo.

## Diagnóstico y sincronización bidireccional
TaxiReserva usa el proveedor de calendario de Android, no una base de eventos separada. En Ajustes elige expresamente la cuenta de Google donde Gemini crea los eventos. La agenda puede leer todos los calendarios visibles y el seleccionado, incluso si este último está oculto; puede limitarse al seleccionado mediante el interruptor. El formulario indica el calendario de destino antes de guardar; la confirmación avisa si es local o no sincronizable. Después de guardar se verifica la fila local y se solicita sincronización, con acceso al evento en la app de calendario. El estado mostrado distingue lectura local de sincronización remota, que depende del adaptador Google/Android. No cambia silenciosamente la configuración de cuentas ni mueve eventos ya creados; conserva los calendarios anteriores. Para comprobar ambas direcciones, verifica primero que se usa la misma cuenta y calendario en Android y calendar.google.com, y luego crea un evento de prueba en cada lado. Los eventos existentes en un calendario local pueden necesitar traslado manual a Google desde la app de calendario del teléfono.

## Gemini y calendario
Activa Google Calendar entre las aplicaciones conectadas de Gemini y sincroniza esa misma cuenta en Android. En TaxiReserva concede lectura/escritura y selecciona el calendario. Puedes pedir a Gemini: "Crea un evento Viaje | El Tunco → Aeropuerto mañana de 8 a 9 a. m., 2 pasajeros, $35". Confirma en Gemini y actualiza TaxiReserva. Se muestran todos los eventos del calendario elegido durante 30 días. La integración usa el calendario compartido, no AppFunctions. El formulario valida horarios, advierte de conflictos y pide confirmación. Edición y borrado mediante calendario nativo. Recordatorios sujetos al proveedor y sus permisos. Los eventos creados directamente en Gemini no pasan por la validación de la app.

## Compilación
Actions → Android APK → Run workflow. La compilación publica exclusivamente una versión de producción firmada; si faltan secretos, termina con un error explícito. Para firma permanente genera una clave JKS con keytool de JDK 17:
    keytool -genkeypair -v -keystore agenda.jks -storetype JKS -alias agenda -keyalg RSA -keysize 2048 -validity 10000
En PowerShell copia el base64:
    [Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path .\agenda.jks))) | Set-Clipboard
En Settings → Secrets and variables → Actions configura ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS (agenda), ANDROID_KEY_PASSWORD. Conserva el JKS y sus contraseñas de manera privada. No los compartas ni subas al repositorio.
El workflow genera el artefacto TaxiReserva, con el archivo TaxiReserva.apk, y verifica la firma y que no sea depurable. Cada compilación exitosa de main (incluida la ejecución manual desde main) publica automáticamente una release firmada v1.0.N, donde N es el número de ejecución. Las etiquetas v* manuales siguen admitidas. No se sobrescriben releases existentes. Conserva la clave y applicationId com.taxisurfcity.agenda. La app incluye un actualizador de APK nativo y cada release adjunta `update.json` con versionCode, identificador y SHA-256.

## Actualizaciones desde TaxiReserva
El código fuente permanece privado. El canal público jose-lainez3/TAXIRESERVA-UPDATES distribuye exclusivamente TaxiReserva.apk y update.json, sin código fuente, notas de commits privados, claves ni datos de reservas. Crear el repositorio público vacío con README y configurar en el repositorio privado el secreto de Actions UPDATES_PUBLISH_TOKEN: token fine-grained limitado al repositorio público, Contents: Read and write. GitHub Actions utiliza este token únicamente en el trabajo publish-public; el APK no contiene ninguna credencial. Sin el secreto, la publicación privada continúa y la distribución pública avisa que está sin configurar. Una vez configurado, ejecutar Android APK desde main. El manifiesto incluye versionCode, versionName, applicationId, size y SHA-256. Las publicaciones públicas se crean como borrador y se hacen visibles al terminar la carga.

Instala manualmente una vez la primera versión que apunta al canal público. La app consulta el manifiesto público al abrirse y cada 15 minutos en primer plano, descarga en caché, comprueba SHA-256, identificador, versionCode creciente y certificado de firma, y ofrece instalarla. No pide token, ni inicio de sesión GitHub. En el primer uso autoriza instalar apps desde TaxiReserva y confirma la instalación. El instalador del sistema requiere consentimiento; no es OTA silencioso de archivos web como FoodOrder. No hay comprobación en segundo plano con la app cerrada. Se eliminan las credenciales de actualización antiguas de las preferencias del dispositivo; revoca cualquier token de lectura anterior desde GitHub. El calendario y los ajustes se conservan al actualizar sobre la misma firma.

## API Gemini opcional
No es necesaria para usar Gemini externo con Calendar. En Cloudflare Workers despliega worker/index.mjs con Wrangler desde worker/:
    npx wrangler login
    npx wrangler secret put GEMINI_API_KEY
    npx wrangler secret put APP_ACCESS_TOKEN
    npx wrangler secret put GEMINI_MODEL
    npx wrangler deploy
Usa una clave de Google AI Studio, token aleatorio privado y modelo activo compatible con generateContent y JSON, sin prefijo models/. Introduce URL HTTPS y token en la app, nunca la clave Gemini. La app solicita permiso antes de enviar texto y genera un borrador, sin guardar automáticamente. Para varios usuarios hace falta autenticación individual y límites de uso.

## Pruebas
MVP: requiere validar compilación, instalación, permisos, eventos de Gemini, conflictos, recordatorios, edición, red caída y actualizaciones firmadas. Worker opcional no desplegado; configura los secretos de firma antes de compilar. No incluye AppFunctions, asignación de conductores, WhatsApp, pagos ni TaxiCMS.
