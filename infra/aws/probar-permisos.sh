#!/bin/bash
# Evidencia de MINIMO PRIVILEGIO. Ejecutar DENTRO de la EC2 (Session Manager):
#   sudo bash /opt/cloud-banking-lab/infra/aws/probar-permisos.sh
# Usa las credenciales temporales del rol de la instancia. Los valores de los secretos NO se muestran.
set -uo pipefail

PROYECTO="${PROYECTO:-cloud-banking}"
TOKEN=$(curl -s -X PUT http://169.254.169.254/latest/api/token -H "X-aws-ec2-metadata-token-ttl-seconds: 60")
REGION=$(curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/placement/region)
export AWS_REGION="$REGION"
ocultar() { sed -E 's/[0-9]{12}/XXXXXXXXXXXX/g'; }

probar() {  # probar "descripcion" esperado(PERMITIDO|DENEGADO) comando...
  local desc="$1" esperado="$2"; shift 2
  if salida=$("$@" 2>&1); then r="PERMITIDO"; else r="DENEGADO"; fi
  local marca="OK"; [ "$r" != "$esperado" ] && marca="REVISAR"
  printf "%-8s %-10s %s\n" "[$marca]" "$r" "$desc"
  [ "$r" = "DENEGADO" ] && echo "$salida" | grep -oE "(AccessDenied|not authorized|UnauthorizedOperation)[^.]*" | head -1 | ocultar | sed 's/^/                    /'
}

echo "Identidad: $(aws sts get-caller-identity --query Arn --output text | ocultar)"
echo
COLA_URL=$(aws sqs get-queue-url --queue-name transferencias-eventos --query QueueUrl --output text 2>/dev/null)
probar "Leer atributos de la cola del proyecto (SQS)"        PERMITIDO aws sqs get-queue-attributes --queue-url "$COLA_URL" --attribute-names ApproximateNumberOfMessages
probar "Leer un secreto del proyecto /$PROYECTO/admin-token" PERMITIDO aws ssm get-parameter --name "/$PROYECTO/admin-token" --with-decryption --query Parameter.Name
probar "Listar TODAS las colas de la cuenta"                 DENEGADO  aws sqs list-queues
probar "Leer un parametro fuera de /$PROYECTO/"              DENEGADO  aws ssm get-parameter --name /otro-proyecto/clave
probar "Listar todos los buckets S3"                         DENEGADO  aws s3api list-buckets
probar "Listar instancias EC2"                               DENEGADO  aws ec2 describe-instances
probar "Crear un usuario IAM"                                DENEGADO  aws iam create-user --user-name intruso
