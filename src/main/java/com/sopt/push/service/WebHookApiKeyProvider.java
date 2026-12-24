package com.sopt.push.service;

import com.sopt.push.config.EnvConfig;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.services.ssm.SsmClient;

/**
 * 웹훅에 넣을 API 키를 SSM SecureString에서 읽는다. 읽은 값은 5분 동안 다시 쓴다. 키를 바꾸면 5분 안에 새 키로 바뀌지만, 다시 읽기에 실패하는 동안은
 * 옛 키를 계속 쓴다.
 *
 * <p>키를 읽지 못해도 푸시와 웹훅은 막지 않는다. 전에 읽은 키가 있으면 그 키로, 없으면 헤더 없이 보내고 다음 웹훅에서 다시 읽는다. 키를 요구하는 서버라면 그 웹훅은
 * 401로 실패한다.
 */
@Slf4j
public class WebHookApiKeyProvider {

  static final Duration CACHE_TTL = Duration.ofMinutes(5);

  private final SsmClient ssmClient;
  private final String parameterName;
  private final Clock clock;
  private String cachedKey;
  private Instant expiresAt = Instant.MIN;

  public WebHookApiKeyProvider(SsmClient ssmClient, EnvConfig envConfig) {
    this(ssmClient, envConfig, Clock.systemUTC());
  }

  WebHookApiKeyProvider(SsmClient ssmClient, EnvConfig envConfig, Clock clock) {
    this.ssmClient = ssmClient;
    this.parameterName = envConfig.getWebhookApiKeyParameter();
    this.clock = clock;
  }

  public synchronized Optional<String> find() {
    Instant now = clock.instant();
    if (parameterName != null && !now.isBefore(expiresAt)) {
      String loaded = load();
      if (loaded != null) {
        cachedKey = loaded;
        // 조회 중에 키가 바뀌어도 5분을 넘기지 않도록 조회를 시작한 시각부터 센다.
        expiresAt = now.plus(CACHE_TTL);
      }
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
      if (isValidHeaderValue(value)) {
        return value;
      }
      log.error("Webhook API key is blank or malformed. parameter={}", parameterName);
    } catch (RuntimeException e) {
      log.error("Failed to load webhook API key. parameter={}", parameterName, e);
    }
    return null;
  }

  /** 헤더에 넣을 수 없는 값이면 HttpRequest가 값 전체를 담은 예외를 던져 키가 로그에 남는다. 공백 없는 ASCII만 받는다. */
  private static boolean isValidHeaderValue(String value) {
    return !value.isEmpty() && value.chars().allMatch(c -> c > ' ' && c < 0x7f);
  }
}
