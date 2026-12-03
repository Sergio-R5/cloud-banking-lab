#!/bin/bash
# Recolecta evidencias de la infraestructura AWS desplegada, con datos sensibles ENMASCARADOS
# (ID de cuenta, nombre/IP publica de la EC2, IP de origen), listas para subir al repositorio publico.
# Ejecutar en AWS CloudShell:   bash infra/aws/recolectar-evidencias.sh
# Opcional: DEMO_LOG=~/demo-aws.log PERMISOS_LOG=~/permisos-aws.log (logs ya generados)
set -uo pipefail

STACK="${STACK:-cloud-banking}"
REGION="${AWS_REGION:-us-east-1}"
export AWS_REGION="$REGION"
FECHA=$(date -u +%Y%m%d)
OUT="${OUT:-$HOME/evidencias-aws}"
mkdir -p "$OUT"

out() { aws cloudformation describe-stacks --stack-name "$STACK" --query "Stacks[0].Outputs[?OutputKey=='$1'].OutputValue" --output text; }
INSTANCIA=$(out InstanciaId)
BUCKET=$(out BucketEvidencias)
COLA_URL=$(out ColaUrl)
CUENTA=$(aws sts get-caller-identity --query Account --output text)
HOST=$(aws ec2 describe-instances --instance-ids "$INSTANCIA" --query 'Reservations[0].Instances[0].PublicDnsName' --output text)
IP=$(aws ec2 describe-instances --instance-ids "$INSTANCIA" --query 'Reservations[0].Instances[0].PublicIpAddress' --output text)

enmascarar() {
  sed -E -e "s/$CUENTA/XXXXXXXXXXXX/g" \
         -e "s/$HOST/<ec2-publica>/g" -e "s/${IP//./\\.}/<ip-ec2>/g" -e "s/${IP//./-}/<ip-ec2>/g" \
         -e 's/"sourceIPAddress":"([0-9]+\.[0-9]+)\.[0-9]+\.[0-9]+"/"sourceIPAddress":"\1.x.x"/g' \
         -e 's/(AWS_ACCESS_KEY_ID|aws_secret|SessionToken)[^ ]*/<oculto>/g'
}

titulo() { printf '\n==================== %s ====================\n' "$*"; }

# 1) Infraestructura desplegada
{
  echo "Evidencias de infraestructura AWS - Cloud Banking Lab - $(date -u '+%Y-%m-%d %H:%M UTC')"
  titulo "Stack CloudFormation"
  aws cloudformation describe-stacks --stack-name "$STACK" --query 'Stacks[0].[StackName,StackStatus,CreationTime]' --output table
  titulo "Recursos del stack"
  aws cloudformation describe-stack-resources --stack-name "$STACK" --query 'StackResources[].[LogicalResourceId,ResourceType,ResourceStatus]' --output table
  titulo "EC2 (IMDSv2, perfil IAM, disco cifrado)"
  aws ec2 describe-instances --instance-ids "$INSTANCIA" --query 'Reservations[0].Instances[0].{Tipo:InstanceType,Estado:State.Name,IMDSv2:MetadataOptions.HttpTokens,HopLimit:MetadataOptions.HttpPutResponseHopLimit,PerfilIAM:IamInstanceProfile.Arn,LlavePEM:KeyName}' --output table
  aws ec2 describe-volumes --filters Name=attachment.instance-id,Values="$INSTANCIA" --query 'Volumes[].{Tamano:Size,Tipo:VolumeType,Cifrado:Encrypted}' --output table
  titulo "Security Group: reglas de entrada (solo 80, sin 22)"
  SG=$(aws ec2 describe-instances --instance-ids "$INSTANCIA" --query 'Reservations[0].Instances[0].SecurityGroups[0].GroupId' --output text)
  aws ec2 describe-security-groups --group-ids "$SG" --query 'SecurityGroups[0].IpPermissions[].{Protocolo:IpProtocol,Desde:FromPort,Hasta:ToPort,Origen:IpRanges[0].CidrIp}' --output table
  titulo "Security Group: reglas de salida"
  aws ec2 describe-security-groups --group-ids "$SG" --query 'SecurityGroups[0].IpPermissionsEgress[].{Protocolo:IpProtocol,Desde:FromPort,Hasta:ToPort,Destino:IpRanges[0].CidrIp}' --output table
  titulo "Rol IAM de la EC2: politicas"
  aws iam list-attached-role-policies --role-name "$STACK-ec2-rol" --query 'AttachedPolicies[].PolicyName' --output text
  aws iam get-role-policy --role-name "$STACK-ec2-rol" --policy-name CloudBankingMinimoPrivilegio --query PolicyDocument --output json
  titulo "SQS: cifrado, DLQ y mensajes"
  aws sqs get-queue-attributes --queue-url "$COLA_URL" --attribute-names SqsManagedSseEnabled RedrivePolicy VisibilityTimeout MessageRetentionPeriod ApproximateNumberOfMessages --output json
  titulo "Secretos en SSM Parameter Store (solo nombres y tipo, NUNCA valores)"
  aws ssm describe-parameters --parameter-filters "Key=Name,Option=BeginsWith,Values=/$STACK/" --query 'Parameters[].[Name,Type]' --output table
  titulo "S3 de evidencias: bloqueo de acceso publico y cifrado"
  aws s3api get-public-access-block --bucket "$BUCKET" --output json
  aws s3api get-bucket-encryption --bucket "$BUCKET" --query 'ServerSideEncryptionConfiguration.Rules[0].ApplyServerSideEncryptionByDefault' --output json
  titulo "CloudWatch Logs: grupo, retencion y streams por servicio"
  aws logs describe-log-groups --log-group-name-prefix "/$STACK/" --query 'logGroups[].[logGroupName,retentionInDays]' --output text
  aws logs describe-log-streams --log-group-name "/$STACK/app" --query "logStreams[].logStreamName" --output text
  titulo "CloudWatch Logs: ejemplo de seguimiento (SAGA / OUTBOX / DUPLICADO)"
  aws logs filter-log-events --log-group-name "/$STACK/app" --filter-pattern '?SAGA ?OUTBOX ?DUPLICADO' --max-items 15 --query 'events[].[logStreamName,message]' --output text | cut -c1-260
  titulo "AWS Budget"
  aws budgets describe-budgets --account-id "$CUENTA" --query 'Budgets[].[BudgetName,BudgetLimit.Amount,BudgetLimit.Unit,TimeUnit]' --output text
  aws budgets describe-notifications-for-budget --account-id "$CUENTA" --budget-name cloud-banking-lab-mensual --query 'Notifications[].[NotificationType,Threshold]' --output text 2>/dev/null
} 2>&1 | enmascarar > "$OUT/infra-aws-$FECHA.txt"

# 2) CloudTrail: eventos de administracion relevantes
{
  echo "Eventos de CloudTrail (historial de eventos, 90 dias) - $(date -u '+%Y-%m-%d %H:%M UTC')"
  echo "Formato: fecha | evento | origen | usuario/rol | recurso"
  for E in CreateStack CreateRole PutRolePolicy RunInstances AuthorizeSecurityGroupIngress CreateQueue PutParameter StartSession SendCommand CreateBudget; do
    aws cloudtrail lookup-events --lookup-attributes AttributeKey=EventName,AttributeValue=$E --max-results 3 \
      --query 'Events[].[EventTime,EventName,EventSource,Username,Resources[0].ResourceName]' --output text
  done
} 2>&1 | enmascarar > "$OUT/cloudtrail-eventos-$FECHA.txt"

# 3) Logs ya generados (demo contra AWS y prueba de permisos IAM)
[ -n "${DEMO_LOG:-}" ] && [ -f "$DEMO_LOG" ] && enmascarar < "$DEMO_LOG" > "$OUT/demo-aws-$FECHA.log"
[ -n "${PERMISOS_LOG:-}" ] && [ -f "$PERMISOS_LOG" ] && enmascarar < "$PERMISOS_LOG" > "$OUT/permisos-iam-$FECHA.log"

# Control final: que no quede el ID de cuenta ni el host publico
if grep -rqE "$CUENTA|$HOST" "$OUT"; then echo "ATENCION: quedaron datos sin enmascarar en $OUT"; exit 1; fi
aws s3 cp "$OUT" "s3://$BUCKET/evidencias-repo/" --recursive --quiet
ls -la "$OUT"
echo "Evidencias enmascaradas en $OUT y copiadas a s3://<bucket-evidencias>/evidencias-repo/"
