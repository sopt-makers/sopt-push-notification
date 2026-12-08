package com.sopt.push.config;

import java.net.URI;
import lombok.Getter;

@Getter
public final class EnvConfig {

  private static final String DYNAMODB_TABLE_ENV_VAR = "DYNAMODB_TABLE";
  private static final String ALL_TOPIC_ARN_ENV_VAR = "ALL_TOPIC_ARN";
  private static final String MAKERS_APP_SERVER_URL = "MAKERS_APP_SERVER_URL";
  private static final String MAKERS_OPERATION_SERVER_URL = "MAKERS_OPERATION_SERVER_URL";
  private static final String OFFICIAL_NOTICE_WEBHOOK_API_KEY = "OFFICIAL_NOTICE_WEBHOOK_API_KEY";
  private static final String PLATFORM_APPLICATION_IOS_ENV = "PLATFORM_APPLICATION_iOS";
  private static final String PLATFORM_APPLICATION_ANDROID_ENV = "PLATFORM_APPLICATION_ANDROID";
  private static final String SLACK_FAILURE_WEBHOOK_URL_ENV = "SLACK_FAILURE_WEBHOOK_URL";

  private final String dynamoDbTableName;
  private final String allTopicArn;
  private final String makersAppServerUrl;
  private final String makersOperationServerUrl;
  private final String officialNoticeWebhookApiKey;
  private final String platformApplicationIosArn;
  private final String platformApplicationAndroidArn;
  private final String slackFailureWebhookUrl;

  public EnvConfig() {
    this.dynamoDbTableName = getRequiredEnv(DYNAMODB_TABLE_ENV_VAR);
    this.allTopicArn = getRequiredEnv(ALL_TOPIC_ARN_ENV_VAR);
    this.makersAppServerUrl = getRequiredEnv(MAKERS_APP_SERVER_URL);
    this.makersOperationServerUrl = getRequiredEnv(MAKERS_OPERATION_SERVER_URL);
    this.officialNoticeWebhookApiKey = getOptionalEnv(OFFICIAL_NOTICE_WEBHOOK_API_KEY);
    if (officialNoticeWebhookApiKey != null
        && !"https".equalsIgnoreCase(URI.create(makersAppServerUrl).getScheme())) {
      throw new IllegalStateException("The official notice webhook key requires an HTTPS app URL.");
    }
    this.platformApplicationIosArn = getRequiredEnv(PLATFORM_APPLICATION_IOS_ENV);
    this.platformApplicationAndroidArn = getRequiredEnv(PLATFORM_APPLICATION_ANDROID_ENV);
    this.slackFailureWebhookUrl = getOptionalEnv(SLACK_FAILURE_WEBHOOK_URL_ENV);
  }

  private static String getRequiredEnv(String key) {
    String value = System.getenv(key);
    if (value == null || value.isBlank()) {
      throw new IllegalStateException("Required environment variable '" + key + "' is not set.");
    }
    return value;
  }

  private static String getOptionalEnv(String key) {
    String value = System.getenv(key);
    return value == null || value.isBlank() ? null : value;
  }
}
