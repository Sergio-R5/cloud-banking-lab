#!/bin/bash
# Crea (solo si no existen) los secretos del proyecto en SSM Parameter Store como SecureString
# (cifrados con KMS, llave administrada aws/ssm). Los valores se generan al azar y NUNCA se imprimen
# ni se guardan en el repositorio. Ejecutar en AWS CloudShell.
set -euo pipefail

PROYECTO="${PROYECTO:-cloud-banking}"
REGION="${AWS_REGION:-us-east-1}"

aleatorio() { openssl rand -base64 32 | tr -d '/+=\n' | cut -c1-28; }

for nombre in db/admin-password db/cuentas-password db/transferencias-password admin-token; do
  ruta="/$PROYECTO/$nombre"
  if aws ssm get-parameter --region "$REGION" --name "$ruta" >/dev/null 2>&1; then
    echo "  ya existe: $ruta (no se modifica)"
  else
    aws ssm put-parameter --region "$REGION" --name "$ruta" --type SecureString \
      --value "$(aleatorio)" --description "Cloud Banking Lab - $nombre" >/dev/null
    echo "  creado:    $ruta (SecureString)"
  fi
done
