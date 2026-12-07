# JG TV Bridge

Proyecto Android con dos aplicaciones: controlador para teléfono Android y agente para TV Android 7.

## Módulos
- `:mobile`: controlador para el Redmi 12C.
- `:tvagent`: agente local para el televisor.

## Estado 0.1.0
Prototipo de conexión HTTP dentro de la red local protegido por token. El agente ofrece `GET /status`. Esta versión todavía no ejecuta comandos ADB, no instala APK ni administra paquetes.

## Compilar
Requisitos: JDK 17, Android SDK Platform 35 y Gradle 8.7.
```bash
gradle assembleDebug
```
APK:
- `mobile/build/outputs/apk/debug/mobile-debug.apk`
- `tvagent/build/outputs/apk/debug/tvagent-debug.apk`

No expongas el puerto del agente a Internet ni abras puertos en el router.
