#!/bin/bash
# Despliega toda la infraestructura en AWS. Ejecutar en AWS CloudShell desde la raiz del repo:
#   git clone https://github.com/Sergio-R5/cloud-banking-lab.git && cd cloud-banking-lab
#   bash infra/aws/desplegar.sh
# Variables opcionales: STACK (cloud-banking), AWS_REGION (us-east-1), TIPO (t3.small), CIDR (0.0.0.0/0)
set -euo pipefail

STACK="${STACK:-cloud-banking}"
REGION="${AWS_REGION:-us-east-1}"
TIPO="${TIPO:-t3.small}"
CIDR="${CIDR:-0.0.0.0/0}"
export AWS_REGION="$REGION"

echo "== 1. Secretos en SSM Parameter Store"
PROYECTO="$STACK" bash "$(dirname "$0")/crear-secretos.sh"

echo "== 2. Validando y desplegando la plantilla CloudFormation ($STACK)"
aws cloudformation validate-template --template-body "file://$(dirname "$0")/cloudbanking-infra.yaml" >/dev/null
aws cloudformation deploy --region "$REGION" --stack-name "$STACK" \
  --template-file "$(dirname "$0")/cloudbanking-infra.yaml" \
  --capabilities CAPABILITY_NAMED_IAM \
  --parameter-overrides NombreProyecto="$STACK" TipoInstancia="$TIPO" CidrPermitidoHttp="$CIDR" \
  --tags Proyecto=cloud-banking-lab Curso=INFO8002

aws cloudformation describe-stacks --region "$REGION" --stack-name "$STACK" \
  --query 'Stacks[0].Outputs[].[OutputKey,OutputValue]' --output table
URL=$(aws cloudformation describe-stacks --region "$REGION" --stack-name "$STACK" \
  --query "Stacks[0].Outputs[?OutputKey=='UrlApi'].OutputValue" --output text)

echo "== 3. Esperando que la EC2 compile y levante los contenedores (puede tardar ~10 min)"
for i in $(seq 1 80); do
  c=$(curl -s -o /dev/null -m 5 -w '%{http_code}' "$URL/transferencias?limite=1" || true)
  if [ "$c" = "200" ]; then
    echo "LISTO: $URL"
    echo "Demo:   BASE_URL=$URL ADMIN_TOKEN=\$(aws ssm get-parameter --name /$STACK/admin-token --with-decryption --query Parameter.Value --output text) bash scripts/demo.sh"
    exit 0
  fi
  sleep 15
done
echo "La API aun no responde. Revisar /var/log/cloud-banking-arranque.log en la EC2 (Session Manager)."
exit 1
