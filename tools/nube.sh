#!/bin/sh
# Prueba el despliegue de la nube en esta PC: HTTPS y WSS a través de Traefik, con una mesa completa
# con cortes de red y otra partida en la que se mata el servidor.
# Usa un proyecto y un volumen propios, que borra al terminar; no toca la partida real.
cd "$(dirname "$0")/.." || exit 1
export PUBLIC_URL=https://localhost:18443 TV_PAIRING_CODE=FAROCOSTA22
dc() { docker compose -p seis-costas-prueba -f compose.coolify.yaml -f tools/proxy.yaml "$@"; }
trap 'dc down -v >/dev/null 2>&1' EXIT
dc up -d --build --quiet-pull || exit 1
export NODE_NO_WARNINGS=1 NODE_TLS_REJECT_UNAUTHORIZED=0 # el certificado de prueba es propio
{ node tools/mesa.mjs "$PUBLIC_URL" "$TV_PAIRING_CODE" &&
  node tools/smoke.mjs "$PUBLIC_URL" "$TV_PAIRING_CODE" "$(dc ps -q seis-costas)"; } || { dc logs --tail 40; exit 1; }
