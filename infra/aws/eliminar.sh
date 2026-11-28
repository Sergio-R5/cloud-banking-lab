#!/bin/bash
# Elimina TODOS los recursos facturables del proyecto (ejecutar en CloudShell).
#   bash infra/aws/eliminar.sh                  -> borra el stack (EC2, VPC, SQS, S3, logs, IAM)
#   BORRAR_SECRETOS=si bash infra/aws/eliminar.sh -> ademas borra los parametros de SSM
set -euo pipefail

STACK="${STACK:-cloud-banking}"
REGION="${AWS_REGION:-us-east-1}"

BUCKET=$(aws cloudformation describe-stacks --region "$REGION" --stack-name "$STACK" \
  --query "Stacks[0].Outputs[?OutputKey=='BucketEvidencias'].OutputValue" --output text 2>/dev/null || true)
if [ -n "$BUCKET" ] && [ "$BUCKET" != "None" ]; then
  echo "Vaciando bucket de evidencias $BUCKET (descargue antes lo que necesite)"
  aws s3 rm "s3://$BUCKET" --recursive --region "$REGION" || true
fi

aws cloudformation delete-stack --region "$REGION" --stack-name "$STACK"
echo "Eliminando stack $STACK..."
aws cloudformation wait stack-delete-complete --region "$REGION" --stack-name "$STACK"
echo "Stack eliminado"

if [ "${BORRAR_SECRETOS:-no}" = "si" ]; then
  for n in db/admin-password db/cuentas-password db/transferencias-password admin-token; do
    aws ssm delete-parameter --region "$REGION" --name "/$STACK/$n" 2>/dev/null && echo "  borrado /$STACK/$n" || true
  done
fi

echo "Verificacion:"
echo "  Instancias activas: $(aws ec2 describe-instances --region "$REGION" --filters Name=tag:Name,Values="$STACK-app" Name=instance-state-name,Values=pending,running,stopping,stopped --query 'length(Reservations[].Instances[])' --output text)"
echo "  Colas: $(aws sqs list-queues --region "$REGION" --queue-name-prefix transferencias-eventos --query 'length(QueueUrls || `[]`)' --output text)"
