#!/usr/bin/env bash
# One-time AWS setup for the live site: steps 3 and 4 of docs/deployment-setup.md.
#
#   AWS_PROFILE=leaseledger-admin ./infra/setup-aws.sh
#
# Creates, or finds if they already exist (so running it twice is safe):
#   - a private S3 bucket for the web app
#   - a CloudFront distribution in front of it (HTTPS, single-page-app routing, no WAF)
#   - the bucket policy that lets only that distribution read the bucket
#   - the GitHub OIDC identity provider and a deploy role limited to this repository's main branch
# and adds the CloudFront address to the photo bucket's CORS rule.
#
# Everything it creates is free at this project's traffic. It creates nothing that bills
# by the hour (no EC2, RDS, NAT gateway, load balancer, Elastic IP or WAF).
set -euo pipefail

export AWS_REGION=ap-south-1
export AWS_PAGER=""
REPO="Suraj8982/LeaseLedger"
# The identity GitHub presents for this repository. Besides the names, it carries the
# account's and repository's permanent numeric IDs, so a repository deleted and recreated
# under the same name (by anyone) gets a different identity and cannot use this role.
# Look them up with: curl https://api.github.com/repos/Suraj8982/LeaseLedger
GITHUB_SUBJECT="repo:Suraj8982@76249575/LeaseLedger@1460467378:ref:refs/heads/main"
PHOTO_BUCKET="leaseledger-bucket-1"
ROLE_NAME="leaseledger-github-deploy"
WORK=$(mktemp -d)
# file:// paths for the AWS CLI. On Windows (Git Bash) the CLI needs a Windows-style path.
f() { if command -v cygpath > /dev/null; then echo "file://$(cygpath -m "$1")"; else echo "file://$1"; fi; }

ACCOUNT=$(aws sts get-caller-identity --query Account --output text)
WEB_BUCKET="leaseledger-web-${ACCOUNT}"   # bucket names are global; the account number makes it unique
echo "Account ${ACCOUNT}, region ${AWS_REGION}"

# ---- 1. Web app bucket: private --------------------------------------------------------
if aws s3api head-bucket --bucket "$WEB_BUCKET" > /dev/null 2>&1; then
  echo "Bucket ${WEB_BUCKET} already exists"
else
  aws s3api create-bucket --bucket "$WEB_BUCKET" \
    --create-bucket-configuration LocationConstraint="$AWS_REGION" > /dev/null
  echo "Created bucket ${WEB_BUCKET}"
fi
aws s3api put-public-access-block --bucket "$WEB_BUCKET" --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true

# A placeholder page until the first real deploy replaces it.
if ! aws s3api head-object --bucket "$WEB_BUCKET" --key index.html > /dev/null 2>&1; then
  printf '<!doctype html><title>LeaseLedger</title><p>LeaseLedger is being deployed.</p>\n' > "$WORK/index.html"
  aws s3 cp "$WORK/index.html" "s3://${WEB_BUCKET}/index.html" --content-type text/html --cache-control no-cache > /dev/null
fi

# ---- 2. Origin access control: CloudFront signs its requests to the bucket ----------------
OAC_ID=$(aws cloudfront list-origin-access-controls \
  --query "OriginAccessControlList.Items[?Name=='leaseledger-web'].Id | [0]" --output text)
if [ "$OAC_ID" = "None" ] || [ -z "$OAC_ID" ]; then
  OAC_ID=$(aws cloudfront create-origin-access-control --origin-access-control-config \
    Name=leaseledger-web,SigningProtocol=sigv4,SigningBehavior=always,OriginAccessControlOriginType=s3 \
    --query OriginAccessControl.Id --output text)
  echo "Created origin access control ${OAC_ID}"
fi

# ---- 3. CloudFront distribution ------------------------------------------------------------
DIST_ID=$(aws cloudfront list-distributions \
  --query "DistributionList.Items[?Comment=='leaseledger-web'].Id | [0]" --output text)
if [ "$DIST_ID" = "None" ] || [ -z "$DIST_ID" ]; then
  cat > "$WORK/distribution.json" <<EOF
{
  "CallerReference": "leaseledger-web-$(date +%s)",
  "Comment": "leaseledger-web",
  "Enabled": true,
  "DefaultRootObject": "index.html",
  "HttpVersion": "http2and3",
  "PriceClass": "PriceClass_All",
  "Origins": {
    "Quantity": 1,
    "Items": [{
      "Id": "web-bucket",
      "DomainName": "${WEB_BUCKET}.s3.${AWS_REGION}.amazonaws.com",
      "OriginAccessControlId": "${OAC_ID}",
      "S3OriginConfig": { "OriginAccessIdentity": "" }
    }]
  },
  "DefaultCacheBehavior": {
    "TargetOriginId": "web-bucket",
    "ViewerProtocolPolicy": "redirect-to-https",
    "CachePolicyId": "658327ea-f89d-4fab-a63d-7e88639e58f6",
    "Compress": true,
    "AllowedMethods": {
      "Quantity": 2, "Items": ["GET", "HEAD"],
      "CachedMethods": { "Quantity": 2, "Items": ["GET", "HEAD"] }
    }
  },
  "CustomErrorResponses": {
    "Quantity": 2,
    "Items": [
      { "ErrorCode": 403, "ResponsePagePath": "/index.html", "ResponseCode": "200", "ErrorCachingMinTTL": 10 },
      { "ErrorCode": 404, "ResponsePagePath": "/index.html", "ResponseCode": "200", "ErrorCachingMinTTL": 10 }
    ]
  }
}
EOF
  # CachePolicyId above is AWS's managed "CachingOptimized" policy. The two error
  # responses send unknown paths such as /leases/7 to index.html, for React Router.
  DIST_ID=$(aws cloudfront create-distribution --distribution-config "$(f "$WORK/distribution.json")" \
    --query Distribution.Id --output text)
  echo "Created CloudFront distribution ${DIST_ID} (it takes a few minutes to reach every edge location)"
fi
DOMAIN=$(aws cloudfront get-distribution --id "$DIST_ID" --query Distribution.DomainName --output text)

# ---- 4. Only this distribution may read the web bucket --------------------------------------
cat > "$WORK/bucket-policy.json" <<EOF
{
  "Version": "2012-10-17",
  "Statement": [{
    "Sid": "AllowCloudFrontOnly",
    "Effect": "Allow",
    "Principal": { "Service": "cloudfront.amazonaws.com" },
    "Action": "s3:GetObject",
    "Resource": "arn:aws:s3:::${WEB_BUCKET}/*",
    "Condition": { "StringEquals": { "AWS:SourceArn": "arn:aws:cloudfront::${ACCOUNT}:distribution/${DIST_ID}" } }
  }]
}
EOF
aws s3api put-bucket-policy --bucket "$WEB_BUCKET" --policy "$(f "$WORK/bucket-policy.json")"

# ---- 5. The live site may upload photos (keeps local development allowed) -------------------
cat > "$WORK/cors.json" <<EOF
{
  "CORSRules": [{
    "AllowedOrigins": ["http://localhost:5173", "https://${DOMAIN}"],
    "AllowedMethods": ["PUT", "GET"],
    "AllowedHeaders": ["*"]
  }]
}
EOF
aws s3api put-bucket-cors --bucket "$PHOTO_BUCKET" --cors-configuration "$(f "$WORK/cors.json")"

# ---- 6. GitHub as an identity provider (OIDC) -----------------------------------------------
OIDC_ARN="arn:aws:iam::${ACCOUNT}:oidc-provider/token.actions.githubusercontent.com"
if aws iam get-open-id-connect-provider --open-id-connect-provider-arn "$OIDC_ARN" > /dev/null 2>&1; then
  echo "GitHub OIDC provider already exists"
else
  aws iam create-open-id-connect-provider --url https://token.actions.githubusercontent.com \
    --client-id-list sts.amazonaws.com > /dev/null
  echo "Created GitHub OIDC provider"
fi

# ---- 7. Deploy role: only workflow runs on this repository's main branch may use it ---------
cat > "$WORK/trust.json" <<EOF
{
  "Version": "2012-10-17",
  "Statement": [{
    "Effect": "Allow",
    "Principal": { "Federated": "${OIDC_ARN}" },
    "Action": "sts:AssumeRoleWithWebIdentity",
    "Condition": {
      "StringEquals": {
        "token.actions.githubusercontent.com:aud": "sts.amazonaws.com",
        "token.actions.githubusercontent.com:sub": "${GITHUB_SUBJECT}"
      }
    }
  }]
}
EOF
if aws iam get-role --role-name "$ROLE_NAME" > /dev/null 2>&1; then
  aws iam update-assume-role-policy --role-name "$ROLE_NAME" --policy-document "$(f "$WORK/trust.json")"
else
  aws iam create-role --role-name "$ROLE_NAME" --max-session-duration 3600 \
    --description "GitHub Actions deploys the LeaseLedger web app (main branch only)" \
    --assume-role-policy-document "$(f "$WORK/trust.json")" > /dev/null
  echo "Created role ${ROLE_NAME}"
fi
cat > "$WORK/deploy-policy.json" <<EOF
{
  "Version": "2012-10-17",
  "Statement": [
    { "Effect": "Allow", "Action": "s3:ListBucket", "Resource": "arn:aws:s3:::${WEB_BUCKET}" },
    { "Effect": "Allow", "Action": ["s3:PutObject", "s3:DeleteObject"], "Resource": "arn:aws:s3:::${WEB_BUCKET}/*" },
    { "Effect": "Allow", "Action": "cloudfront:CreateInvalidation",
      "Resource": "arn:aws:cloudfront::${ACCOUNT}:distribution/${DIST_ID}" }
  ]
}
EOF
aws iam put-role-policy --role-name "$ROLE_NAME" --policy-name deploy-web \
  --policy-document "$(f "$WORK/deploy-policy.json")"
ROLE_ARN=$(aws iam get-role --role-name "$ROLE_NAME" --query Role.Arn --output text)

rm -rf "$WORK"
cat <<EOF

Done. Values for the next steps:
  Web app address (LEASELEDGER_CORS_ORIGINS on Render):  https://${DOMAIN}
  GitHub variable WEB_BUCKET:                            ${WEB_BUCKET}
  GitHub variable CLOUDFRONT_DISTRIBUTION_ID:            ${DIST_ID}
  GitHub variable AWS_DEPLOY_ROLE_ARN:                   ${ROLE_ARN}
EOF
