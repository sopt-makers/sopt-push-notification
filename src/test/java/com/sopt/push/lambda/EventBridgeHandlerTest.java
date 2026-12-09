package com.sopt.push.lambda;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sopt.push.common.ExternalException;
import com.sopt.push.service.SendPushFacade;
import com.sopt.push.service.WebHookService;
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
  @DisplayName("대상 발송이 성공하면 성공 콜백만 보낸다")
  void sendSuccessNotifiesSuccess() {
    when(sendPushFacade.sendPush(any())).thenReturn(true);

    String result = handler.handleRequest(event("send"), null);

    assertEquals(EventBridgeHandler.PROCESSED, result);
    verify(webHookService).scheduleSuccessWebHook(ALARM_ID);
    verify(webHookService, never()).scheduleFailureWebHook(anyString());
  }

  @Test
  @DisplayName("대상 발송이 전원 실패하거나 토큰 보유 대상이 없으면 실패 콜백을 보낸다")
  void sendFailureNotifiesFailure() {
    when(sendPushFacade.sendPush(any())).thenReturn(false);

    String result = handler.handleRequest(event("send"), null);

    assertEquals(EventBridgeHandler.FAILED, result);
    verify(webHookService).scheduleFailureWebHook(ALARM_ID);
    verify(webHookService, never()).scheduleSuccessWebHook(anyString());
  }

  @Test
  @DisplayName("발송 중 예외(앱 서버 웹훅 실패 포함)가 나면 실패 콜백을 보낸다")
  void sendExceptionNotifiesFailure() {
    when(sendPushFacade.sendPush(any()))
        .thenThrow(new ExternalException("APP SERVER webhook failed", null));

    String result = handler.handleRequest(event("send"), null);

    assertEquals(EventBridgeHandler.FAILED, result);
    verify(webHookService).scheduleFailureWebHook(ALARM_ID);
  }

  @Test
  @DisplayName("전체 발송의 토픽 발송이 실패하면 실패 콜백을 보낸다")
  void sendAllExceptionNotifiesFailure() {
    when(sendPushFacade.sendPushAll(any()))
        .thenThrow(new ExternalException("Send Push All error", null));

    handler.handleRequest(event("sendAll"), null);

    verify(webHookService).scheduleFailureWebHook(ALARM_ID);
  }

  @Test
  @DisplayName("전체 발송의 앱 서버 웹훅이 실패하면 실패 콜백을 보낸다")
  void sendAllWebhookFailureNotifiesFailure() {
    when(sendPushFacade.sendPushAll(any())).thenReturn(false);

    handler.handleRequest(event("sendAll"), null);

    verify(webHookService).scheduleFailureWebHook(ALARM_ID);
    verify(webHookService, never()).scheduleSuccessWebHook(anyString());
  }

  @Test
  @DisplayName("모르는 카테고리 같은 입력 오류면 발송하지 않고 실패 콜백을 보낸다")
  void invalidBodyNotifiesFailure() {
    Map<String, Object> event =
        Map.of(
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
                    ALARM_ID),
                "body",
                Map.of(
                    "title",
                    "제목",
                    "content",
                    "본문",
                    "category",
                    "UNKNOWN",
                    "userIds",
                    List.of("1"))));

    String result = handler.handleRequest(event, null);

    assertEquals(EventBridgeHandler.FAILED, result);
    verify(sendPushFacade, never()).sendPush(any());
    verify(webHookService).scheduleFailureWebHook(ALARM_ID);
  }

  @Test
  @DisplayName("성공 콜백이 실패해도 실패 콜백을 보내지 않는다")
  void successCallbackFailureDoesNotSendFailureCallback() {
    when(sendPushFacade.sendPush(any())).thenReturn(true);
    doThrow(new ExternalException("OPERATION SERVER webhook failed", null))
        .when(webHookService)
        .scheduleSuccessWebHook(ALARM_ID);

    String result = handler.handleRequest(event("send"), null);

    assertEquals(EventBridgeHandler.PROCESSED, result);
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
  @DisplayName("detail이 없으면 알림 ID를 알 수 없어 콜백을 보내지 않는다")
  void missingDetailSendsNoCallback() {
    assertEquals(EventBridgeHandler.FAILED, handler.handleRequest(Map.of(), null));
    verify(webHookService, never()).scheduleFailureWebHook(any());
    verify(webHookService, never()).scheduleSuccessWebHook(any());
  }

  private static Map<String, Object> event(String action) {
    Map<String, Object> body =
        action.equals("send")
            ? Map.of("title", "제목", "content", "본문", "category", "NOTICE", "userIds", List.of("1"))
            : Map.of("title", "제목", "content", "본문", "category", "NOTICE");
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
