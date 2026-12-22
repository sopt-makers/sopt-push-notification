package com.sopt.push.client;

import static com.sopt.push.common.Constants.SSM_API_CALL_TIMEOUT_SECONDS;

import java.time.Duration;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.services.ssm.SsmClient;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SsmClientProvider {

  private static final SsmClient SSM_CLIENT;

  static {
    SSM_CLIENT =
        SsmClient.builder()
            .overrideConfiguration(
                config -> config.apiCallTimeout(Duration.ofSeconds(SSM_API_CALL_TIMEOUT_SECONDS)))
            .build();
  }

  public static SsmClient getClient() {
    return SSM_CLIENT;
  }
}
