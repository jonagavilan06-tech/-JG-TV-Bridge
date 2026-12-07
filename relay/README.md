# JG TV Bridge Relay

Intermediario HTTPS entre una integración autorizada de ChatGPT y el móvil. El móvil abrirá un WebSocket saliente; el relay no necesita acceder a la IP privada de la TV.

## Estado inicial

- `GET /health`: comprobación pública del Worker.
- `GET /device/ws?token=...`: canal WebSocket autenticado para el móvil.
- `GET /v1/status`: estado del canal móvil, protegido por Bearer.
- `POST /v1/command`: envía una solicitud permitida al móvil. En esta versión solo acepta `tv_status`.
- El móvil debe responder por WebSocket con el mismo `id` recibido.

## Secretos requeridos

Configurar en Cloudflare, nunca dentro del repositorio:

- `CHATGPT_API_KEY`: clave larga y aleatoria para la integración externa.
- `DEVICE_TOKEN`: clave larga y aleatoria exclusiva para el móvil.

## Despliegue

Desde la carpeta `relay`, con Node.js y npm:

```bash
npm install
npx wrangler login
npx wrangler secret put CHATGPT_API_KEY
npx wrangler secret put DEVICE_TOKEN
npm run typecheck
npm run deploy
```

El primer despliegue crea el Durable Object SQLite. El plan gratuito tiene límites diarios; no habilitar facturación ni cambiar a un plan pago para esta prueba.

## Protocolo del móvil

El móvil se conecta a `wss://TU-WORKER.workers.dev/device/ws`, enviando `Authorization: Bearer DEVICE_TOKEN` en el encabezado de la conexión.

El relay envía:
```json
{"type":"command","id":"uuid","action":"tv_status","parameters":{}}
```

El móvil responde:
```json
{"type":"result","id":"uuid","ok":true,"result":{"connected":true,"tv":{"status":"online"}}}
```

La API externa usa `Authorization: Bearer CHATGPT_API_KEY`. No exponer el token del dispositivo ni la clave de API en APK públicos, logs o repositorios.
