package com.leaseledger.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under "leaseledger.storage". Region and endpoint are shared with the other
 * AWS clients and live in {@link com.leaseledger.config.AwsProperties}.
 *
 * @param bucket S3 bucket that holds uploaded files
 */
@ConfigurationProperties("leaseledger.storage")
public record StorageProperties(String bucket) {
}
