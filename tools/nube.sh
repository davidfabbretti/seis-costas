#!/bin/sh
# Prueba el despliegue de la nube en esta PC, con la misma cadena que producción (Nginx con TLS → Traefik → contenedor):
# una mesa completa con cortes de red y otra partida en la que se mata el servidor.
# Usa un proyecto y un volumen propios, que borra al terminar; no toca la partida real.
cd "$(dirname "$0")/.." || exit 1
export PUBLIC_URL=https://localhost:18443 TV_PAIRING_CODE=FAROCOSTA22 NGINX_DIR="$PWD/build/nube"
mkdir -p "$NGINX_DIR"
openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj /CN=localhost -keyout "$NGINX_DIR/clave.pem" -out "$NGINX_DIR/cert.pem" 2>/dev/null || exit 1
# Se prueba el archivo real; solo cambian el dominio, el destino y lo que en producción agrega Certbot.
sed -e 's/listen 80;/listen 443 ssl; ssl_certificate conf.d\/cert.pem; ssl_certificate_key conf.d\/clave.pem;/' \
    -e 's/server_name .*;/server_name localhost;/' -e 's/10\.10\.0\.30:80/traefik:80/' deploy/nginx.conf > "$NGINX_DIR/default.conf"
dc() { docker compose -p seis-costas-prueba -f compose.coolify.yaml -f tools/proxy.yaml "$@"; }
trap 'dc down -v >/dev/null 2>&1' EXIT
dc up -d --build --quiet-pull || exit 1
export NODE_NO_WARNINGS=1 NODE_TLS_REJECT_UNAUTHORIZED=0 # el certificado de prueba es propio
{ node tools/mesa.mjs "$PUBLIC_URL" "$TV_PAIRING_CODE" &&
  node tools/smoke.mjs "$PUBLIC_URL" "$TV_PAIRING_CODE" "$(dc ps -q seis-costas)"; } || { dc logs --tail 40; exit 1; }
