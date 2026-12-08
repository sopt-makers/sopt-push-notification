package com.sopt.push.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sopt.push.config.EnvConfig;
import com.sopt.push.dto.PushSuccessMessageDto;
import com.sopt.push.enums.Category;
import com.sopt.push.enums.WebHookType;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WebHookServiceTest {

  @Mock private HttpClient httpClient;
  @Mock private EnvConfig envConfig;
  @Mock private HttpResponse<String> response;

  private WebHookService webHookService;

  @BeforeEach
  void setUp() throws Exception {
    when(response.statusCode()).thenReturn(200);
    when(httpClient.<String>send(any(HttpRequest.class), any())).thenReturn(response);
    webHookService = new WebHookService(httpClient, envConfig);
  }

  @Test
  void sendsKeyOnlyOnConfiguredOfficialNoticeCallback() throws Exception {
    when(envConfig.getMakersAppServerUrl()).thenReturn("https://app.example/notification");
    when(envConfig.getOfficialNoticeWebhookApiKey()).thenReturn("test-key");

    webHookService.pushSuccessWebHook(message(Category.OFFICIAL_NOTICE, 42L));

    assertEquals("test-key", capturedRequest().headers().firstValue("apiKey").orElseThrow());
  }

  @Test
  void keepsOfficialNoticeCallbackCompatibleWhenKeyIsNotConfigured() throws Exception {
    when(envConfig.getMakersAppServerUrl()).thenReturn("https://app.example/notification");

    webHookService.pushSuccessWebHook(message(Category.OFFICIAL_NOTICE, 42L));

    assertTrue(capturedRequest().headers().firstValue("apiKey").isEmpty());
  }

  @Test
  void doesNotAttachKeyToOrdinaryNotifications() throws Exception {
    when(envConfig.getMakersAppServerUrl()).thenReturn("https://app.example/notification");

    webHookService.pushSuccessWebHook(message(Category.NEWS, null));

    assertTrue(capturedRequest().headers().firstValue("apiKey").isEmpty());
  }

  @Test
  void neverAttachesAppKeyToOperationCallback() throws Exception {
    when(envConfig.getMakersOperationServerUrl()).thenReturn("https://operation.example/alarms");

    webHookService.scheduleSuccessWebHook("42");

    HttpRequest request = capturedRequest();
    assertEquals("PATCH", request.method());
    assertTrue(request.headers().firstValue("apiKey").isEmpty());
  }

  private PushSuccessMessageDto message(Category category, Long noticeId) {
    return new PushSuccessMessageDto(
        "uuid", "title", "body", category, WebHookType.SEND, null, null, Set.of("1"), noticeId);
  }

  private HttpRequest capturedRequest() throws Exception {
    var captor = ArgumentCaptor.forClass(HttpRequest.class);
    verify(httpClient).send(captor.capture(), any());
    return captor.getValue();
  }
}
