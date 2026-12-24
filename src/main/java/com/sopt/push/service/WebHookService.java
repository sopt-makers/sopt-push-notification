package com.sopt.push.service;

import static com.sopt.push.common.Constants.FORMATTER;
import static com.sopt.push.common.Constants.HEADER_API_KEY;
import static com.sopt.push.common.Constants.HEADER_CONTENT_TYPE;
import static com.sopt.push.common.Constants.HEADER_SERVICE_NAME;
import static com.sopt.push.common.Constants.HTTPS;
import static com.sopt.push.common.Constants.HTTP_METHOD_PATCH;
import static com.sopt.push.common.Constants.HTTP_METHOD_POST;
import static com.sopt.push.common.Constants.HTTP_REQUEST_TIMEOUT_SECONDS;
import static com.sopt.push.common.Constants.MEDIA_TYPE_APPLICATION_JSON;
import static com.sopt.push.common.Constants.SYSTEM_NAME_APP_SERVER;
import static com.sopt.push.common.Constants.SYSTEM_NAME_OPERATION_SERVER;
import static com.sopt.push.common.Constants.TIME_ZONE_KST;
import static com.sopt.push.common.Constants.URL_PATH_FORMAT_FAILURE;
import static com.sopt.push.common.Constants.URL_PATH_FORMAT_ID;
import static com.sopt.push.common.Constants.WEBHOOK_SERVICE_NAME;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sopt.push.common.ExternalException;
import com.sopt.push.common.StatusCode;
import com.sopt.push.config.EnvConfig;
import com.sopt.push.config.ObjectMapperConfig;
import com.sopt.push.dto.PushSuccessMessageDto;
import com.sopt.push.dto.ScheduleSuccessWebHookDto;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class WebHookService {

  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;
  private final EnvConfig envConfig;
  private final WebHookApiKeyProvider apiKeyProvider;

  public WebHookService(
      HttpClient httpClient, EnvConfig envConfig, WebHookApiKeyProvider apiKeyProvider) {
    this.httpClient = httpClient;
    this.objectMapper = ObjectMapperConfig.getObjectMapper();
    this.envConfig = envConfig;
    this.apiKeyProvider = apiKeyProvider;
  }

  /** 앱 서버에 수신자별 알림 등록을 요청한다. 푸시는 이미 나간 상태이므로, 호출하는 쪽은 실패해도 발송을 실패로 만들지 않는다. */
  public void pushSuccessWebHook(PushSuccessMessageDto dto) {
    sendWebhook(
        envConfig.getMakersAppServerUrl(), HTTP_METHOD_POST, toJson(dto), SYSTEM_NAME_APP_SERVER);
  }

  public void scheduleSuccessWebHook(String alarmId) {
    validateAlarmId(alarmId);

    String url =
        String.format(URL_PATH_FORMAT_ID, envConfig.getMakersOperationServerUrl(), alarmId);

    ScheduleSuccessWebHookDto dto =
        new ScheduleSuccessWebHookDto(
            ZonedDateTime.now(ZoneId.of(TIME_ZONE_KST)).format(FORMATTER));

    String body = toJson(dto);
    sendWebhook(url, HTTP_METHOD_PATCH, body, SYSTEM_NAME_OPERATION_SERVER);
  }

  /**
   * 예약 발송이 실패했다고 operation 서버에 알린다(PATCH {url}/{alarmId}/failure, 본문 없음). operation은 이 알림을 FAILED로
   * 기록한다. 이 경로를 받지 않는 서버는 오류 응답을 주고, 호출하는 쪽은 로그만 남긴다.
   */
  public void scheduleFailureWebHook(String alarmId) {
    validateAlarmId(alarmId);

    String url =
        String.format(URL_PATH_FORMAT_FAILURE, envConfig.getMakersOperationServerUrl(), alarmId);
    sendWebhook(url, HTTP_METHOD_PATCH, "", SYSTEM_NAME_OPERATION_SERVER);
  }

  private void sendWebhook(String url, String method, String body, String systemName) {
    try {
      HttpRequest request = createRequest(url, method, body);

      HttpResponse<String> response =
          httpClient.send(request, HttpResponse.BodyHandlers.ofString());

      checkResponse(response, systemName);

    } catch (IOException | InterruptedException e) {
      log.error("{} webhook failed", systemName, e);
      if (e instanceof InterruptedException) {
        Thread.currentThread().interrupt();
      }
      throw new ExternalException(systemName + " webhook failed", e);
    }
  }

  private String toJson(Object dto) {
    try {
      return objectMapper.writeValueAsString(dto);
    } catch (Exception e) {
      throw new ExternalException("Failed to serialize webhook body", e);
    }
  }

  private void checkResponse(HttpResponse<String> response, String systemName) {
    int status = response.statusCode();

    if (!isSuccess(status)) {
      String error =
          String.format(
              "%s webhook failed with status %d and body: %s", systemName, status, response.body());
      log.error(error);
      throw new ExternalException(error, null);
    }
  }

  private HttpRequest createRequest(String url, String method, String body) {
    URI uri = URI.create(url);
    HttpRequest.Builder builder =
        HttpRequest.newBuilder()
            .uri(uri)
            .header(HEADER_CONTENT_TYPE, MEDIA_TYPE_APPLICATION_JSON)
            .method(method, HttpRequest.BodyPublishers.ofString(body))
            .timeout(Duration.ofSeconds(HTTP_REQUEST_TIMEOUT_SECONDS));
    if (!HTTPS.equalsIgnoreCase(uri.getScheme())) {
      log.error("Webhook URL is not HTTPS. Sending without API key.");
      return builder.build();
    }
    apiKeyProvider
        .find()
        .ifPresent(
            apiKey ->
                builder
                    .header(HEADER_API_KEY, apiKey)
                    .header(HEADER_SERVICE_NAME, WEBHOOK_SERVICE_NAME));
    return builder.build();
  }

  private boolean isSuccess(int status) {
    return status >= StatusCode.OK && status < StatusCode.MULTIPLE_CHOICES;
  }

  private void validateAlarmId(String alarmId) {
    if (alarmId == null || alarmId.isBlank()) {
      throw new IllegalArgumentException("schedule alarm id not defined");
    }
  }
}
