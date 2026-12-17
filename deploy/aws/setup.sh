#!/usr/bin/env bash
# Provisions CampaignOps on AWS: EKS + ECR + RDS PostgreSQL + MSK + Secrets Manager.
# Prerequisites: aws CLI v2 (logged in), eksctl, kubectl, helm, docker.
# Usage: AWS_REGION=ap-south-1 APP_DOMAIN=campaignops.example.com ./deploy/aws/setup.sh
set -euo pipefail

: "${AWS_REGION:=ap-south-1}"
: "${APP_DOMAIN:?set APP_DOMAIN, e.g. campaignops.example.com}"
CLUSTER=campaignops
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
REGISTRY="$ACCOUNT_ID.dkr.ecr.$AWS_REGION.amazonaws.com"
ROOT=$(cd "$(dirname "$0")/../.." && pwd)

step() { printf '\n==> %s\n' "$*"; }

step "EKS cluster (≈15 min)"
eksctl get cluster --name "$CLUSTER" --region "$AWS_REGION" >/dev/null 2>&1 \
  || eksctl create cluster -f "$ROOT/deploy/aws/eksctl-cluster.yaml"
VPC_ID=$(aws eks describe-cluster --name "$CLUSTER" --region "$AWS_REGION" --query cluster.resourcesVpcConfig.vpcId --output text)
NODE_SG=$(aws eks describe-cluster --name "$CLUSTER" --region "$AWS_REGION" --query cluster.resourcesVpcConfig.clusterSecurityGroupId --output text)
PRIVATE_SUBNETS=$(aws ec2 describe-subnets --region "$AWS_REGION" \
  --filters "Name=vpc-id,Values=$VPC_ID" "Name=tag:kubernetes.io/role/internal-elb,Values=1" \
  --query 'Subnets[].SubnetId' --output text)

step "Cluster add-ons: AWS Load Balancer Controller and External Secrets Operator"
helm repo add eks https://aws.github.io/eks-charts >/dev/null
helm repo add external-secrets https://charts.external-secrets.io >/dev/null
helm repo update >/dev/null
helm upgrade --install aws-load-balancer-controller eks/aws-load-balancer-controller -n kube-system \
  --set clusterName="$CLUSTER" --set serviceAccount.create=false --set serviceAccount.name=aws-load-balancer-controller
helm upgrade --install external-secrets external-secrets/external-secrets -n external-secrets --create-namespace \
  --set serviceAccount.create=false --set serviceAccount.name=external-secrets

step "ECR repositories and images"
for repo in campaignops-backend campaignops-frontend; do
  aws ecr describe-repositories --region "$AWS_REGION" --repository-names "$repo" >/dev/null 2>&1 \
    || aws ecr create-repository --region "$AWS_REGION" --repository-name "$repo" --image-scanning-configuration scanOnPush=true >/dev/null
done
aws ecr get-login-password --region "$AWS_REGION" | docker login --username AWS --password-stdin "$REGISTRY"
docker build -t "$REGISTRY/campaignops-backend:latest" "$ROOT/backend"
docker build -t "$REGISTRY/campaignops-frontend:latest" "$ROOT/frontend"
docker push "$REGISTRY/campaignops-backend:latest"
docker push "$REGISTRY/campaignops-frontend:latest"

step "Security group shared by RDS and MSK, reachable only from the cluster"
DATA_SG=$(aws ec2 describe-security-groups --region "$AWS_REGION" \
  --filters "Name=group-name,Values=campaignops-data" "Name=vpc-id,Values=$VPC_ID" --query 'SecurityGroups[0].GroupId' --output text)
if [[ "$DATA_SG" == "None" ]]; then
  DATA_SG=$(aws ec2 create-security-group --region "$AWS_REGION" --group-name campaignops-data \
    --description "CampaignOps RDS and MSK" --vpc-id "$VPC_ID" --query GroupId --output text)
  aws ec2 authorize-security-group-ingress --region "$AWS_REGION" --group-id "$DATA_SG" --protocol tcp --port 5432 --source-group "$NODE_SG"
  aws ec2 authorize-security-group-ingress --region "$AWS_REGION" --group-id "$DATA_SG" --protocol tcp --port 9094 --source-group "$NODE_SG"
fi

step "Secrets Manager: database and JWT credentials"
DB_PASSWORD=$(openssl rand -base64 24 | tr -d '/+=')
JWT_SECRET=$(openssl rand -base64 48)
if ! aws secretsmanager describe-secret --region "$AWS_REGION" --secret-id campaignops/prod >/dev/null 2>&1; then
  aws secretsmanager create-secret --region "$AWS_REGION" --name campaignops/prod \
    --secret-string "{\"DB_USERNAME\":\"campaignops\",\"DB_PASSWORD\":\"$DB_PASSWORD\",\"JWT_SECRET\":\"$JWT_SECRET\"}" >/dev/null
else
  DB_PASSWORD=$(aws secretsmanager get-secret-value --region "$AWS_REGION" --secret-id campaignops/prod \
    --query SecretString --output text | python3 -c 'import json,sys; print(json.load(sys.stdin)["DB_PASSWORD"])')
fi

step "RDS PostgreSQL 16 (≈10 min)"
aws rds describe-db-subnet-groups --region "$AWS_REGION" --db-subnet-group-name campaignops >/dev/null 2>&1 \
  || aws rds create-db-subnet-group --region "$AWS_REGION" --db-subnet-group-name campaignops \
       --db-subnet-group-description "CampaignOps" --subnet-ids $PRIVATE_SUBNETS >/dev/null
aws rds describe-db-instances --region "$AWS_REGION" --db-instance-identifier campaignops >/dev/null 2>&1 \
  || aws rds create-db-instance --region "$AWS_REGION" --db-instance-identifier campaignops \
       --engine postgres --engine-version 16 --db-instance-class db.t4g.micro --allocated-storage 20 \
       --db-name campaignops --master-username campaignops --master-user-password "$DB_PASSWORD" \
       --db-subnet-group-name campaignops --vpc-security-group-ids "$DATA_SG" \
       --backup-retention-period 7 --storage-encrypted --no-publicly-accessible >/dev/null
aws rds wait db-instance-available --region "$AWS_REGION" --db-instance-identifier campaignops
RDS_ENDPOINT=$(aws rds describe-db-instances --region "$AWS_REGION" --db-instance-identifier campaignops \
  --query 'DBInstances[0].Endpoint.Address' --output text)

step "Amazon MSK: 3-broker cluster, TLS in transit (≈25 min)"
MSK_ARN=$(aws kafka list-clusters-v2 --region "$AWS_REGION" --cluster-name-filter campaignops \
  --query 'ClusterInfoList[0].ClusterArn' --output text)
if [[ "$MSK_ARN" == "None" ]]; then
  read -r -a SUBNET_ARRAY <<< "$PRIVATE_SUBNETS"
  MSK_ARN=$(aws kafka create-cluster --region "$AWS_REGION" --cluster-name campaignops --kafka-version 3.6.0 \
    --number-of-broker-nodes 3 \
    --broker-node-group-info "{\"InstanceType\":\"kafka.t3.small\",\"ClientSubnets\":[\"${SUBNET_ARRAY[0]}\",\"${SUBNET_ARRAY[1]}\",\"${SUBNET_ARRAY[2]}\"],\"SecurityGroups\":[\"$DATA_SG\"]}" \
    --encryption-info '{"EncryptionInTransit":{"ClientBroker":"TLS","InCluster":true}}' \
    --query ClusterArn --output text)
fi
until [[ "$(aws kafka describe-cluster-v2 --region "$AWS_REGION" --cluster-arn "$MSK_ARN" --query ClusterInfo.State --output text)" == "ACTIVE" ]]; do
  sleep 30
done
MSK_BROKERS=$(aws kafka get-bootstrap-brokers --region "$AWS_REGION" --cluster-arn "$MSK_ARN" --query BootstrapBrokerStringTls --output text)

step "Render the overlay and deploy"
OVERLAY="$ROOT/deploy/k8s/overlays/aws"
RENDERED=$(mktemp -d)
cp -r "$ROOT/deploy/k8s/base" "$RENDERED/base"
mkdir -p "$RENDERED/overlays" && cp -r "$OVERLAY" "$RENDERED/overlays/aws"
CERT_ARN=$(aws acm list-certificates --region "$AWS_REGION" \
  --query "CertificateSummaryList[?DomainName=='$APP_DOMAIN'].CertificateArn | [0]" --output text)
sed -i \
  -e "s|<RDS_ENDPOINT>|$RDS_ENDPOINT|g" -e "s|<MSK_TLS_BOOTSTRAP_BROKERS>|$MSK_BROKERS|g" \
  -e "s|<APP_DOMAIN>|$APP_DOMAIN|g" -e "s|<AWS_ACCOUNT_ID>|$ACCOUNT_ID|g" -e "s|<AWS_REGION>|$AWS_REGION|g" \
  -e "s|<ACM_CERTIFICATE_ARN>|$CERT_ARN|g" \
  "$RENDERED"/overlays/aws/*.yaml
kubectl apply -k "$RENDERED/overlays/aws"
kubectl -n campaignops rollout status deploy/backend --timeout=10m
kubectl -n campaignops rollout status deploy/frontend --timeout=5m

ALB=$(kubectl -n campaignops get ingress campaignops -o jsonpath='{.status.loadBalancer.ingress[0].hostname}')
step "Done. Point $APP_DOMAIN (CNAME/alias) at $ALB"
