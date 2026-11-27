#!/bin/sh
# Runs inside the LocalStack container at startup. Creates the notification queue and
# its dead-letter queue, in the region the app uses by default.
set -e
REGION=me-central-1
DLQ_URL=$(awslocal --region "$REGION" sqs create-queue --queue-name leaseledger-notifications-dlq \
  --query QueueUrl --output text)
DLQ_ARN=$(awslocal --region "$REGION" sqs get-queue-attributes --queue-url "$DLQ_URL" \
  --attribute-names QueueArn --query Attributes.QueueArn --output text)

# A message that fails 5 times moves to the dead-letter queue instead of retrying forever.
# VisibilityTimeout: after a consumer takes a message, how long it stays hidden before
# SQS offers it again (if the consumer has not deleted it by then).
cat > /tmp/queue-attributes.json <<EOF
{
  "VisibilityTimeout": "60",
  "RedrivePolicy": "{\"deadLetterTargetArn\":\"$DLQ_ARN\",\"maxReceiveCount\":\"5\"}"
}
EOF
awslocal --region "$REGION" sqs create-queue --queue-name leaseledger-notifications \
  --attributes file:///tmp/queue-attributes.json
