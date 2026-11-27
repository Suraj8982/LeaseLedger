package com.leaseledger.storage;

import com.leaseledger.config.AwsProperties;
import java.net.URI;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfig {

    /** Makes API calls to S3 (used here to check and delete objects). */
    @Bean
    S3Client s3Client(AwsProperties aws, AwsCredentialsProvider credentials) {
        var builder = S3Client.builder()
                .region(Region.of(aws.region()))
                .credentialsProvider(credentials);
        if (aws.usesEmulator()) {
            // Path-style (http://host/bucket/key): the emulator has no per-bucket hostnames.
            builder.endpointOverride(URI.create(aws.endpoint())).forcePathStyle(true);
        }
        return builder.build();
    }

    /** Signs URLs. Makes no network calls: a presigned URL is computed locally from the credentials. */
    @Bean
    S3Presigner s3Presigner(AwsProperties aws, AwsCredentialsProvider credentials) {
        var builder = S3Presigner.builder()
                .region(Region.of(aws.region()))
                .credentialsProvider(credentials);
        if (aws.usesEmulator()) {
            builder.endpointOverride(URI.create(aws.endpoint()))
                    .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build());
        }
        return builder.build();
    }
}
