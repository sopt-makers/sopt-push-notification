package com.sopt.push.lambda;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sopt.push.config.EnvConfig;
import com.sopt.push.dto.UserTokenInfoDto;
import com.sopt.push.enums.Platform;
import com.sopt.push.service.DeviceTokenService;
import com.sopt.push.service.EndpointFacade;
import com.sopt.push.service.HistoryService;
import com.sopt.push.service.NotificationService;
import com.sopt.push.service.SendPushFacade;
import com.sopt.push.service.UserService;
import com.sopt.push.service.WebHookApiKeyProvider;
import com.sopt.push.service.WebHookService;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 핸들러·facade·웹훅을 실제 객체로 묶어, "푸시가 나갔는가" 판정이 서비스 경계를 넘어서도 맞는지 본다. 외부 호출만 mock이다. */
@ExtendWith(MockitoExtension.class)
class EventBridgeHandlerFlowTest {

  private static final String OPERATION_URL = "https://operation.example/api/v1/alarms";

  @Mock private NotificationService notificationService;
  @Mock private HistoryService historyService;
  @Mock private UserService userService;
  @Mock private DeviceTokenService deviceTokenService;
  @Mock private EndpointFacade endpointFacade;
  @Mock private HttpClient httpClient;
  @Mock private EnvConfig envConfig;
  @Mock private WebHookApiKeyProvider apiKeyProvider;
  @Mock private HttpResponse<String> response;

  private EventBridgeHandler handler;

  @BeforeEach
  void setUp() {
    WebHookService webHookService = new WebHookService(httpClient, envConfig, apiKeyProvider);
    SendPushFacade sendPushFacade =
        new SendPushFacade(
            notificationService,
            webHookService,
            historyService,
            userService,
            deviceTokenService,
            endpointFacade);
    handler = new EventBridgeHandler(sendPushFacade, webHookService);
  }

  @Test
  @DisplayName("푸시가 나간 뒤 앱 서버 URL 설정 오류로 웹훅이 실패해도 성공 콜백을 보낸다(숫자 alarmId)")
  void invalidAppServerUrlAfterDeliveryNotifiesSuccess() throws Exception {
    when(userService.findTokenByUserIds(anySet()))
        .thenReturn(Set.of(new UserTokenInfoDto("1", "token", "arn", Platform.ANDROID, null)));
    when(notificationService.platformPush(any(), any(), any(), any(), any(), any(), any(), any()))
        .thenReturn("sns-id");
    when(envConfig.getMakersAppServerUrl()).thenReturn("not a url");
    when(envConfig.getMakersOperationServerUrl()).thenReturn(OPERATION_URL);
    when(response.statusCode()).thenReturn(200);
    when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
        .thenReturn(response);

    assertEquals(EventBridgeHandler.PROCESSED, handler.handleRequest(sendEvent(197L), null));

    ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
    verify(httpClient).send(request.capture(), any(HttpResponse.BodyHandler.class));
    assertEquals(OPERATION_URL + "/197", request.getValue().uri().toString());
    verify(historyService).createLog(any());
  }

  private static Map<String, Object> sendEvent(Object alarmId) {
    return Map.of(
        "detail",
        Map.of(
            "header",
            Map.of(
                "action",
                "send",
                "transactionId",
                "tx",
                "service",
                "operation",
                "alarmId",
                alarmId),
            "body",
            Map.of("title", "제목", "content", "본문", "category", "NOTICE", "userIds", List.of("1"))));
  }
}
