package com.leaseledger.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;

@Configuration
@EnableConfigurationProperties(AwsProperties.class)
public class AwsConfig {

    @Bean
    AwsCredentialsProvider awsCredentials(AwsProperties aws) {
        return credentialsFor(aws);
    }

    /**
     * Where AWS credentials come from.
     *
     * <p>On real AWS: the default chain. On an EC2 instance that resolves to the
     * instance's IAM role, so there are no access keys in this project's code or config
     * at all. Against the local emulator: fixed dummy values, which it accepts.
     */
    public static AwsCredentialsProvider credentialsFor(AwsProperties aws) {
        return aws.usesEmulator()
                ? StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"))
                : DefaultCredentialsProvider.create();
    }
}
