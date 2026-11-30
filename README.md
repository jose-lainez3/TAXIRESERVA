# TAXIRESERVA

Aplicación Android independiente de Taxi Surf City. Android 8+, Java 17, calendario nativo. No requiere Android Studio ni altera TaxiCMS.

## Interfaz
Dashboard oscuro con resumen del día, asistente Gemini y próximos tres viajes. Navegación fija: Inicio, Agenda, IA, Viajes y Ajustes. La agenda muestra todos los eventos del calendario elegido; el dashboard y Viajes reconocen títulos de viaje, taxi, traslado, tour, transporte o rutas con flecha. Los pendientes son viajes de hoy cuyo fin aún no ha pasado, y los ingresos previstos son la suma de tarifas indicadas en sus descripciones; no representan cobros reales. Sin calendario autorizado se muestran guiones, no datos ficticios.

## Dictado y sincronización
El botón principal dicta y prepara un borrador con un intérprete local sin clave API. Reconoce rutas desde/hacia, hoy/mañana/pasado mañana, fechas numéricas, horas de 24 horas o con AM/PM explícito, pasajeros y tarifas numéricas; las horas ambiguas y campos faltantes requieren confirmación. La duración inicial de una hora es editable. Se conserva el texto dictado en notas. El conductor puede asignarse opcionalmente en el formulario. Gemini API continúa disponible como alternativa. Se escuchan cambios del proveedor local mientras la aplicación está abierta y se vuelve a leer cada 30 segundos; el botón Sincronizar solicita una sincronización al proveedor Android de la cuenta seleccionada. La llegada de eventos remotos depende de Google/Android y de que la cuenta sincronice. La agenda muestra todos los eventos del calendario seleccionado, y los viajes se reconocen por prefijos de transporte o flecha de ruta. La última lectura local no equivale a confirmación de sincronización remota.

## Gemini y calendario
Activa Google Calendar entre las aplicaciones conectadas de Gemini y sincroniza esa misma cuenta en Android. En TaxiReserva concede lectura/escritura y selecciona el calendario. Puedes pedir a Gemini: "Crea un evento Viaje | El Tunco → Aeropuerto mañana de 8 a 9 a. m., 2 pasajeros, $35". Confirma en Gemini y actualiza TaxiReserva. Se muestran todos los eventos del calendario elegido durante 30 días. La integración usa el calendario compartido, no AppFunctions. El formulario valida horarios, advierte de conflictos y pide confirmación. Edición y borrado mediante calendario nativo. Recordatorios sujetos al proveedor y sus permisos. Los eventos creados directamente en Gemini no pasan por la validación de la app.

## Compilación
Actions → Android APK → Run workflow. La compilación publica exclusivamente una versión de producción firmada; si faltan secretos, termina con un error explícito. Para firma permanente genera una clave JKS con keytool de JDK 17:
    keytool -genkeypair -v -keystore agenda.jks -storetype JKS -alias agenda -keyalg RSA -keysize 2048 -validity 10000
En PowerShell copia el base64:
    [Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path .\agenda.jks))) | Set-Clipboard
En Settings → Secrets and variables → Actions configura ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS (agenda), ANDROID_KEY_PASSWORD. Conserva el JKS y sus contraseñas de manera privada. No los compartas ni subas al repositorio.
El workflow genera el artefacto TaxiReserva, con el archivo TaxiReserva.apk, y verifica la firma y que no sea depurable. Cada compilación exitosa de main (incluida la ejecución manual desde main) publica automáticamente una release firmada v1.0.N, donde N es el número de ejecución. Las etiquetas v* manuales siguen admitidas. No se sobrescriben releases existentes. Conserva la clave y applicationId com.taxisurfcity.agenda. La app abre la página Releases, requiere sesión GitHub para repositorio privado y confirmación de instalación. No descarga automáticamente.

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
