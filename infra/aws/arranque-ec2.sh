#!/bin/bash
# Se ejecuta EN LA EC2 al arrancar (lo invoca el user data de la plantilla CloudFormation).
# 1) Lee los secretos desde SSM Parameter Store usando el ROL IAM de la instancia (sin claves).
# 2) Genera el archivo .env con permisos 600 (solo root puede leerlo).
# 3) Levanta los contenedores con el override de AWS (SQS real, logs en CloudWatch, puerto 80).
# Uso: arranque-ec2.sh <proyecto> <region> <grupo-logs> <nombre-cola>
set -euo pipefail

PROYECTO="$1"
REGION="$2"
GRUPO_LOGS="$3"
COLA="$4"
DIR=/opt/cloud-banking-lab

leer_secreto() {
  aws ssm get-parameter --region "$REGION" --name "/$PROYECTO/$1" --with-decryption \
    --query Parameter.Value --output text
}

cd "$DIR"
umask 077
{
  echo "POSTGRES_ADMIN_USER=admin"
  echo "POSTGRES_ADMIN_PASSWORD=$(leer_secreto db/admin-password)"
  echo "CUENTAS_DB_PASSWORD=$(leer_secreto db/cuentas-password)"
  echo "TRANSFERENCIAS_DB_PASSWORD=$(leer_secreto db/transferencias-password)"
  echo "ADMIN_TOKEN=$(leer_secreto admin-token)"
  echo "AWS_REGION=$REGION"
  echo "SQS_COLA=$COLA"
  echo "LOG_GROUP=$GRUPO_LOGS"
} > .env
chmod 600 .env
echo "Secretos leidos desde SSM (/$PROYECTO/*) y guardados en $DIR/.env (600)"

docker compose -f docker-compose.yml -f docker-compose.aws.yml up -d --build
docker compose -f docker-compose.yml -f docker-compose.aws.yml ps
