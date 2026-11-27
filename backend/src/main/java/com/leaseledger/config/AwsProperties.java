package com.leaseledger.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings shared by every AWS client in the app (S3 and SQS).
 *
 * @param region   AWS region, for example me-central-1
 * @param endpoint blank for real AWS. Set (for example http://localhost:4566) to send
 *                 every AWS call to a local emulator instead.
 */
@ConfigurationProperties("leaseledger.aws")
public record AwsProperties(String region, String endpoint) {

    public boolean usesEmulator() {
        return endpoint != null && !endpoint.isBlank();
    }
}
