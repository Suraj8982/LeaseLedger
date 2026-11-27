package com.leaseledger.notification;

import com.leaseledger.config.AwsProperties;
import java.net.URI;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration
@EnableConfigurationProperties(NotificationProperties.class)
public class NotificationConfig {

    @Bean
    @ConditionalOnProperty(name = "leaseledger.notifications.enabled", havingValue = "true")
    SqsClient sqsClient(AwsProperties aws, AwsCredentialsProvider credentials) {
        var builder = SqsClient.builder()
                .region(Region.of(aws.region()))
                .credentialsProvider(credentials);
        if (aws.usesEmulator()) {
            builder.endpointOverride(URI.create(aws.endpoint()));
        }
        return builder.build();
    }

    /**
     * Real SMTP if a mail server is configured (spring.mail.host), otherwise write
     * emails to the log. Locally that server is Mailpit; on AWS it could be SES, which
     * offers an SMTP interface, with no code change.
     */
    @Bean
    EmailSender emailSender(ObjectProvider<JavaMailSender> mailSender, NotificationProperties properties) {
        JavaMailSender smtp = mailSender.getIfAvailable();
        return smtp != null ? new SmtpEmailSender(smtp, properties.from()) : new LoggingEmailSender();
    }
}
