package com.sopt.push.config;

import com.sopt.push.client.DynamoDbClientProvider;
import com.sopt.push.client.SnsClientProvider;
import com.sopt.push.client.SsmClientProvider;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.ssm.SsmClient;

public class AwsConfig {

  private final EnvConfig envConfig;

  public AwsConfig(EnvConfig envConfig) {
    this.envConfig = envConfig;
  }

  public DynamoDbEnhancedClient dynamoClient() {
    return DynamoDbClientProvider.getClient();
  }

  public SnsClient snsClient() {
    return SnsClientProvider.getClient();
  }

  public SsmClient ssmClient() {
    return SsmClientProvider.getClient();
  }

  public String tableName() {
    return envConfig.getDynamoDbTableName();
  }
}
