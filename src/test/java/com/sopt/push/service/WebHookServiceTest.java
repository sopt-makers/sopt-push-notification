package com.sopt.push.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sopt.push.common.ExternalException;
import com.sopt.push.config.EnvConfig;
import com.sopt.push.dto.PushSuccessMessageDto;
import com.sopt.push.enums.Category;
import com.sopt.push.enums.WebHookType;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WebHookServiceTest {

  @Mock private HttpClient httpClient;
  @Mock private EnvConfig envConfig;
  @Mock private WebHookApiKeyProvider apiKeyProvider;
  @Mock private HttpResponse<String> response;

  private WebHookService webHookService;

  @BeforeEach
  void setUp() {
    webHookService = new WebHookService(httpClient, envConfig, apiKeyProvider);
    lenient()
        .when(envConfig.getMakersOperationServerUrl())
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

  @ParameterizedTest
  @ValueSource(ints = {400, 404})
  @DisplayName("operation이 실패 콜백을 거절하면(400 받는 조건 불일치, 404 경로 없음) 예외를 던진다")
  void failureWebhookRejectedThrows(int status) throws Exception {
    when(response.statusCode()).thenReturn(status);
    when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
        .thenReturn(response);

    assertThrows(ExternalException.class, () -> webHookService.scheduleFailureWebHook("197"));
  }

  @Test
  @DisplayName("앱 서버 웹훅과 성공·실패 콜백 모두 API 키와 서비스 이름 헤더를 넣는다")
  void sendsApiKeyHeaders() throws Exception {
    when(envConfig.getMakersAppServerUrl()).thenReturn("https://app.example/webhook");
    when(apiKeyProvider.find()).thenReturn(Optional.of("test-key"));
    givenResponse(200);

    webHookService.pushSuccessWebHook(dto());
    webHookService.scheduleSuccessWebHook("197");
    webHookService.scheduleFailureWebHook("197");

    ArgumentCaptor<HttpRequest> requests = ArgumentCaptor.forClass(HttpRequest.class);
    verify(httpClient, times(3)).send(requests.capture(), any(HttpResponse.BodyHandler.class));
    for (HttpRequest request : requests.getAllValues()) {
      assertEquals(List.of("test-key"), request.headers().allValues("X-Api-Key"));
      assertEquals(List.of("push"), request.headers().allValues("X-Service-Name"));
    }
  }

  @Test
  @DisplayName("키가 없으면 두 헤더 없이 보낸다")
  void sendsWithoutHeadersWhenKeyMissing() throws Exception {
    when(apiKeyProvider.find()).thenReturn(Optional.empty());
    givenResponse(204);

    webHookService.scheduleFailureWebHook("197");

    ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
    verify(httpClient).send(request.capture(), any(HttpResponse.BodyHandler.class));
    assertTrue(request.getValue().headers().firstValue("X-Api-Key").isEmpty());
    assertTrue(request.getValue().headers().firstValue("X-Service-Name").isEmpty());
  }

  @Test
  @DisplayName("HTTPS가 아닌 주소에는 키를 읽지도 넣지도 않고 보낸다")
  void sendsWithoutKeyWhenUrlIsNotHttps() throws Exception {
    when(envConfig.getMakersOperationServerUrl()).thenReturn("http://operation.example/alarms");
    givenResponse(204);

    webHookService.scheduleFailureWebHook("197");

    ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
    verify(httpClient).send(request.capture(), any(HttpResponse.BodyHandler.class));
    assertTrue(request.getValue().headers().firstValue("X-Api-Key").isEmpty());
    verifyNoInteractions(apiKeyProvider);
  }

  private void givenResponse(int status) throws Exception {
    when(response.statusCode()).thenReturn(status);
    when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
        .thenReturn(response);
  }

  private static PushSuccessMessageDto dto() {
    return new PushSuccessMessageDto(
        "m", "제목", "본문", Category.NOTICE, WebHookType.SEND, null, null, Set.of("1"), null);
  }
}
