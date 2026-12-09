package com.sopt.push.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sopt.push.common.ExternalException;
import com.sopt.push.config.EnvConfig;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
  void setUp() {
    webHookService = new WebHookService(httpClient, envConfig);
    when(envConfig.getMakersOperationServerUrl())
        .thenReturn("https://operation.example/api/v1/alarms");
  }

  @Test
  @DisplayName("실패 콜백은 본문 없이 {url}/{alarmId}/failure로 PATCH를 보낸다")
  void failureWebhookPatchesFailurePath() throws Exception {
    when(response.statusCode()).thenReturn(204);
    when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
        .thenReturn(response);

    webHookService.scheduleFailureWebHook("197");

    ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
    verify(httpClient).send(request.capture(), any(HttpResponse.BodyHandler.class));
    assertEquals(
        "https://operation.example/api/v1/alarms/197/failure", request.getValue().uri().toString());
    assertEquals("PATCH", request.getValue().method());
    assertEquals(0L, request.getValue().bodyPublisher().orElseThrow().contentLength());
  }

  @Test
  @DisplayName("operation이 실패 콜백을 거절하면(404·400) 예외를 던진다")
  void failureWebhookRejectedThrows() throws Exception {
    when(response.statusCode()).thenReturn(404);
    when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
        .thenReturn(response);

    assertThrows(ExternalException.class, () -> webHookService.scheduleFailureWebHook("197"));
  }
}
