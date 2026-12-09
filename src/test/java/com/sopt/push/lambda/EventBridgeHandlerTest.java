package com.sopt.push.lambda;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sopt.push.common.AppServerWebHookException;
import com.sopt.push.common.ExternalException;
import com.sopt.push.service.SendPushFacade;
import com.sopt.push.service.WebHookService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EventBridgeHandlerTest {

  private static final String ALARM_ID = "197";

  @Mock private SendPushFacade sendPushFacade;
  @Mock private WebHookService webHookService;

  private EventBridgeHandler handler;

  @BeforeEach
  void setUp() {
    handler = new EventBridgeHandler(sendPushFacade, webHookService);
  }

  @Test
  @DisplayName("대상 발송이 한 명에게라도 나가면 성공 콜백만 보낸다")
  void sendDeliveredNotifiesSuccess() {
    when(sendPushFacade.sendPush(any())).thenReturn(true);

    assertEquals(EventBridgeHandler.PROCESSED, handler.handleRequest(event("send"), null));
    assertSuccessCallbackOnly();
  }

  @Test
  @DisplayName("전체 발송이 끝나면 성공 콜백만 보낸다")
  void sendAllNotifiesSuccess() {
    assertEquals(EventBridgeHandler.PROCESSED, handler.handleRequest(event("sendAll"), null));
    verify(sendPushFacade).sendPushAll(any());
    assertSuccessCallbackOnly();
  }

  @Test
  @DisplayName("푸시는 나갔지만 앱 서버 웹훅이 실패하면 성공으로 본다(다시 보내면 중복 발송)")
  void appServerWebhookFailureIsSuccess() {
    when(sendPushFacade.sendPush(any()))
        .thenThrow(new AppServerWebHookException("APP SERVER webhook failed", null));

    assertEquals(EventBridgeHandler.PROCESSED, handler.handleRequest(event("send"), null));
    assertSuccessCallbackOnly();
  }

  @Test
  @DisplayName("토큰 보유 대상이 없거나 전원 실패해 아무에게도 안 나가면 실패 콜백을 보낸다")
  void notDeliveredNotifiesFailure() {
    when(sendPushFacade.sendPush(any())).thenReturn(false);

    assertEquals(EventBridgeHandler.FAILED, handler.handleRequest(event("send"), null));
    assertFailureCallbackOnly();
  }

  @Test
  @DisplayName("전체 발송의 토픽 발송이 실패하면 실패 콜백을 보낸다")
  void topicFailureNotifiesFailure() {
    doThrow(new ExternalException("Send Push All error", null))
        .when(sendPushFacade)
        .sendPushAll(any());

    assertEquals(EventBridgeHandler.FAILED, handler.handleRequest(event("sendAll"), null));
    assertFailureCallbackOnly();
  }

  @Test
  @DisplayName("모르는 카테고리 같은 입력 오류면 발송하지 않고 실패 콜백을 보낸다")
  void invalidBodyNotifiesFailure() {
    Map<String, Object> body = new HashMap<>(sendBody());
    body.put("category", "UNKNOWN");

    assertEquals(EventBridgeHandler.FAILED, handler.handleRequest(event("send", body), null));
    verify(sendPushFacade, never()).sendPush(any());
    assertFailureCallbackOnly();
  }

  @Test
  @DisplayName("header의 action·service 값이 잘못돼 detail 변환이 실패해도 알림 ID가 있으면 실패 콜백을 보낸다")
  void invalidHeaderValueNotifiesFailure() {
    Map<String, Object> wrongAction =
        Map.of(
            "detail",
            Map.of(
                "header",
                Map.of(
                    "action",
                    "sendTypo",
                    "transactionId",
                    "tx",
                    "service",
                    "operation",
                    "alarmId",
                    ALARM_ID),
                "body",
                sendBody()));

    assertEquals(EventBridgeHandler.FAILED, handler.handleRequest(wrongAction, null));
    verifyNoInteractions(sendPushFacade);
    assertFailureCallbackOnly();
  }

  @Test
  @DisplayName("성공 콜백이 실패해도 실패 콜백을 보내지 않는다")
  void successCallbackFailureDoesNotSendFailureCallback() {
    when(sendPushFacade.sendPush(any())).thenReturn(true);
    doThrow(new ExternalException("OPERATION SERVER webhook failed", null))
        .when(webHookService)
        .scheduleSuccessWebHook(ALARM_ID);

    assertEquals(EventBridgeHandler.PROCESSED, handler.handleRequest(event("send"), null));
    verify(webHookService, never()).scheduleFailureWebHook(anyString());
  }

  @Test
  @DisplayName("실패 콜백이 실패해도 예외를 밖으로 던지지 않는다")
  void failureCallbackFailureIsSwallowed() {
    when(sendPushFacade.sendPush(any())).thenReturn(false);
    doThrow(new ExternalException("OPERATION SERVER webhook failed with status 404", null))
        .when(webHookService)
        .scheduleFailureWebHook(ALARM_ID);

    assertEquals(EventBridgeHandler.FAILED, handler.handleRequest(event("send"), null));
  }

  @Test
  @DisplayName("detail이 없으면 발송도 콜백도 하지 않는다")
  void unreadableDetailDoesNothing() {
    assertEquals(EventBridgeHandler.FAILED, handler.handleRequest(Map.of(), null));
    verifyNoInteractions(sendPushFacade, webHookService);
  }

  @Test
  @DisplayName("header나 alarmId가 없으면 알림을 특정할 수 없어 발송도 콜백도 하지 않는다")
  void missingAlarmIdDoesNothing() {
    Map<String, Object> noHeader = Map.of("detail", Map.of("body", sendBody()));
    Map<String, Object> noAlarmId =
        Map.of(
            "detail",
            Map.of(
                "header",
                Map.of("action", "send", "transactionId", "tx", "service", "operation"),
                "body",
                sendBody()));

    assertEquals(EventBridgeHandler.FAILED, handler.handleRequest(noHeader, null));
    assertEquals(EventBridgeHandler.FAILED, handler.handleRequest(noAlarmId, null));
    verifyNoInteractions(sendPushFacade, webHookService);
  }

  private void assertSuccessCallbackOnly() {
    verify(webHookService).scheduleSuccessWebHook(ALARM_ID);
    verify(webHookService, never()).scheduleFailureWebHook(anyString());
  }

  private void assertFailureCallbackOnly() {
    verify(webHookService).scheduleFailureWebHook(ALARM_ID);
    verify(webHookService, never()).scheduleSuccessWebHook(anyString());
  }

  private static Map<String, Object> sendBody() {
    return Map.of("title", "제목", "content", "본문", "category", "NOTICE", "userIds", List.of("1"));
  }

  private static Map<String, Object> event(String action) {
    Map<String, Object> body =
        action.equals("send")
            ? sendBody()
            : Map.of("title", "제목", "content", "본문", "category", "NOTICE");
    return event(action, body);
  }

  private static Map<String, Object> event(String action, Map<String, Object> body) {
    return Map.of(
        "detail",
        Map.of(
            "header",
            Map.of(
                "action",
                action,
                "transactionId",
                "tx",
                "service",
                "operation",
                "alarmId",
                ALARM_ID),
            "body",
            body));
  }
}
