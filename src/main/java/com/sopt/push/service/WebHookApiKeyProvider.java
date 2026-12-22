package com.sopt.push.service;

import com.sopt.push.config.EnvConfig;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.services.ssm.SsmClient;

/**
 * 웹훅에 넣을 API 키를 SSM SecureString에서 읽는다. 읽은 값은 실행 환경이 살아 있는 동안 다시 쓰므로, 키를 바꾸면 Lambda를 다시 배포해야 한다.
 *
 * <p>키를 읽지 못해도 푸시와 웹훅은 막지 않는다. 헤더 없이 보내고 다음 웹훅에서 다시 읽는다. 키를 요구하는 서버라면 그 웹훅은 401로 실패한다.
 */
@Slf4j
public class WebHookApiKeyProvider {

  private final SsmClient ssmClient;
  private final String parameterName;
  private volatile String cachedKey;

  public WebHookApiKeyProvider(SsmClient ssmClient, EnvConfig envConfig) {
    this.ssmClient = ssmClient;
    this.parameterName = envConfig.getWebhookApiKeyParameter();
  }

  public Optional<String> find() {
    if (cachedKey == null && parameterName != null) {
      cachedKey = load();
    }
    return Optional.ofNullable(cachedKey);
  }

  private String load() {
    try {
      String value =
          ssmClient
              .getParameter(request -> request.name(parameterName).withDecryption(true))
              .parameter()
              .value()
              .strip();
      if (!value.isEmpty()) {
        return value;
      }
      log.error("Webhook API key is blank. parameter={}", parameterName);
    } catch (RuntimeException e) {
      log.error("Failed to load webhook API key. parameter={}", parameterName, e);
    }
    return null;
  }
}
