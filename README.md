# JG TV Bridge

Proyecto Android con dos aplicaciones: controlador para teléfono Android y agente para TV Android 7, comunicados mediante un relay WebSocket.

## Módulos
- `:mobile`: controlador para Android.
- `:tvagent`: agente local para el televisor.
- `relay`: Cloudflare Worker y Durable Object para transportar órdenes autorizadas.

## Funciones implementadas
- Vinculación inicial por QR y credenciales locales.
- Estado de la TV y reconexión persistente.
- Control local del volumen: consultar, subir, bajar y establecer porcentaje.
- Apertura de aplicaciones permitidas: YouTube, YouTube móvil, Netflix, Prime Video y Disney+.
- Transporte de órdenes mediante el relay con validación de acciones permitidas.

La disponibilidad de cada aplicación depende de que esté instalada y tenga una actividad de inicio. El control de volumen opera sobre el flujo multimedia de Android; el firmware del televisor puede limitar su efecto sobre el volumen físico.

## Seguridad
- El agente local requiere el encabezado `X-JG-Token`.
- El relay valida `DEVICE_TOKEN` para el WebSocket y `CHATGPT_API_KEY` para su API.
- No se permite ejecutar comandos de shell arbitrarios ni aplicaciones fuera de la lista autorizada.
- No expongas el puerto local 8765 a Internet ni abras puertos en el router.

## Compilar
Requisitos: JDK 17, Android SDK Platform 35 y Gradle 8.7.

```bash
gradle assembleDebug
```

APK:
- `mobile/build/outputs/apk/debug/mobile-debug.apk`
- `tvagent/build/outputs/apk/debug/tvagent-debug.apk`
