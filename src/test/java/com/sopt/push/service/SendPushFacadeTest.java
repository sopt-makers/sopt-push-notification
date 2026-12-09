package com.sopt.push.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sopt.push.common.AppServerWebHookException;
import com.sopt.push.common.ExternalException;
import com.sopt.push.common.InvalidEndpointException;
import com.sopt.push.dto.PushSuccessMessageDto;
import com.sopt.push.dto.RequestSendAllPushMessageDto;
import com.sopt.push.dto.RequestSendPushMessageDto;
import com.sopt.push.dto.UserTokenInfoDto;
import com.sopt.push.enums.Category;
import com.sopt.push.enums.Platform;
import com.sopt.push.enums.Services;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SendPushFacadeTest {

  @Mock private NotificationService notificationService;
  @Mock private WebHookService webHookService;
  @Mock private HistoryService historyService;
  @Mock private UserService userService;
  @Mock private DeviceTokenService deviceTokenService;
  @Mock private EndpointFacade endpointFacade;

  private SendPushFacade sendPushFacade;

  @BeforeEach
  void setUp() {
    sendPushFacade =
        new SendPushFacade(
            notificationService,
            webHookService,
            historyService,
            userService,
            deviceTokenService,
            endpointFacade);
  }

  @Test
  @DisplayName("전체 발송 웹훅에 공지 ID를 전달한다")
  void sendAllPassesNoticeIdToWebhook() {
    when(notificationService.allTopicPush(any(), any(), any(), any(), any(), any()))
        .thenReturn("sns-id");

    sendPushFacade.sendPushAll(
        new RequestSendAllPushMessageDto(
            "tx", Services.OPERATION, "제목", "본문", Category.OFFICIAL_NOTICE, null, null, 7L));

    PushSuccessMessageDto webhook = captureWebhook();
    assertEquals(Category.OFFICIAL_NOTICE, webhook.category());
    assertEquals(7L, webhook.noticeId());
  }

  @Test
  @DisplayName("대상 발송 웹훅에 공지 ID를 전달한다")
  void sendPassesNoticeIdToWebhook() {
    when(userService.findTokenByUserIds(anySet()))
        .thenReturn(Set.of(new UserTokenInfoDto("1", "token", "arn", Platform.ANDROID, null)));
    when(notificationService.platformPush(any(), any(), any(), any(), any(), any(), any(), any()))
        .thenReturn("sns-id");

    sendPushFacade.sendPush(
        new RequestSendPushMessageDto(
            "tx",
            Services.OPERATION,
            Set.of("1"),
            "제목",
            "본문",
            Category.OFFICIAL_NOTICE,
            null,
            null,
            7L));

    assertEquals(7L, captureWebhook().noticeId());
  }

  @Test
  @DisplayName("공지 ID가 없는 기존 발송은 웹훅에도 공지 ID가 없다")
  void sendWithoutNoticeIdKeepsWebhookUnchanged() {
    when(userService.findTokenByUserIds(anySet()))
        .thenReturn(Set.of(new UserTokenInfoDto("1", "token", "arn", Platform.ANDROID, null)));
    when(notificationService.platformPush(any(), any(), any(), any(), any(), any(), any(), any()))
        .thenReturn("sns-id");

    sendPushFacade.sendPush(
        new RequestSendPushMessageDto(
            "tx", Services.CREW, Set.of("1"), "제목", "본문", Category.NEWS, null, null, null));

    assertNull(captureWebhook().noticeId());
  }

  @Test
  @DisplayName("대상 발송: 한 명이라도 보내면 true, 일부만 실패해도 true")
  void sendReturnsTrueWhenAnyDelivered() {
    when(userService.findTokenByUserIds(anySet()))
        .thenReturn(
            Set.of(
                new UserTokenInfoDto("1", "token1", "arn1", Platform.ANDROID, null),
                new UserTokenInfoDto("2", "token2", "arn2", Platform.IOS, null)));
    when(notificationService.platformPush(
            eq("arn1"), any(), any(), any(), any(), any(), any(), any()))
        .thenReturn("sns-id");
    when(notificationService.platformPush(
            eq("arn2"), any(), any(), any(), any(), any(), any(), any()))
        .thenThrow(new ExternalException("fail", null));

    assertTrue(sendPushFacade.sendPush(sendRequest()));
  }

  @Test
  @DisplayName("대상 발송: 무효 토큰 정리가 실패해도 다른 대상에게 보내고 true를 반환한다")
  void sendContinuesWhenInvalidTokenCleanFails() {
    UserTokenInfoDto invalid = new UserTokenInfoDto("1", "token1", "arn1", Platform.ANDROID, null);
    when(userService.findTokenByUserIds(anySet()))
        .thenReturn(
            Set.of(invalid, new UserTokenInfoDto("2", "token2", "arn2", Platform.IOS, null)));
    when(notificationService.platformPush(
            eq("arn1"), any(), any(), any(), any(), any(), any(), any()))
        .thenThrow(new InvalidEndpointException("arn1", null));
    when(notificationService.platformPush(
            eq("arn2"), any(), any(), any(), any(), any(), any(), any()))
        .thenReturn("sns-id");
    doThrow(new RuntimeException("DynamoDB error")).when(endpointFacade).clean(invalid);

    assertTrue(sendPushFacade.sendPush(sendRequest()));
    verify(notificationService)
        .platformPush(eq("arn2"), any(), any(), any(), any(), any(), any(), any());
    verify(historyService).createLog(any());
    verify(webHookService).pushSuccessWebHook(any());
  }

  @Test
  @DisplayName("대상 발송: 전원 실패하면 false이고 기록은 남기되 웹훅은 보내지 않는다")
  void sendReturnsFalseWhenAllFailed() {
    givenOneUser();
    when(notificationService.platformPush(any(), any(), any(), any(), any(), any(), any(), any()))
        .thenThrow(new ExternalException("fail", null));

    assertFalse(sendPushFacade.sendPush(sendRequest()));
    verify(historyService).createLog(any());
    verify(webHookService, never()).pushSuccessWebHook(any());
  }

  @Test
  @DisplayName("대상 발송: 토큰이 있는 대상이 없으면 false")
  void sendReturnsFalseWhenNoTokens() {
    when(userService.findTokenByUserIds(anySet())).thenReturn(Set.of());

    assertFalse(sendPushFacade.sendPush(sendRequest()));
  }

  @Test
  @DisplayName("대상 발송: 발송 기록 저장이 실패해도 나간 발송은 true이고 웹훅을 보낸다")
  void sendIgnoresHistoryFailure() {
    givenOneUserDelivered();
    doThrow(new RuntimeException("DynamoDB error")).when(historyService).createLog(any());

    assertTrue(sendPushFacade.sendPush(sendRequest()));
    verify(webHookService).pushSuccessWebHook(any());
  }

  @Test
  @DisplayName("대상 발송: 웹훅이 실패하면 기록을 남긴 뒤 예외를 그대로 던진다(즉시 발송 동작 유지)")
  void sendRecordsHistoryBeforeWebhookFailure() {
    givenOneUserDelivered();
    doThrow(new AppServerWebHookException("APP SERVER webhook failed", null))
        .when(webHookService)
        .pushSuccessWebHook(any());

    assertThrows(AppServerWebHookException.class, () -> sendPushFacade.sendPush(sendRequest()));
    InOrder order = inOrder(historyService, webHookService);
    order.verify(historyService).createLog(any());
    order.verify(webHookService).pushSuccessWebHook(any());
  }

  @Test
  @DisplayName("전체 발송: 앱 서버 웹훅이 실패해도 예외를 던지지 않고 기록을 남긴다")
  void sendAllSwallowsWebhookFailure() {
    when(notificationService.allTopicPush(any(), any(), any(), any(), any(), any()))
        .thenReturn("sns-id");
    doThrow(new AppServerWebHookException("APP SERVER webhook failed", null))
        .when(webHookService)
        .pushSuccessWebHook(any());

    assertDoesNotThrow(() -> sendPushFacade.sendPushAll(sendAllRequest()));
    verify(historyService).createLog(any());
  }

  private void givenOneUser() {
    when(userService.findTokenByUserIds(anySet()))
        .thenReturn(Set.of(new UserTokenInfoDto("1", "token", "arn", Platform.ANDROID, null)));
  }

  private void givenOneUserDelivered() {
    givenOneUser();
    when(notificationService.platformPush(any(), any(), any(), any(), any(), any(), any(), any()))
        .thenReturn("sns-id");
  }

  private static RequestSendPushMessageDto sendRequest() {
    return new RequestSendPushMessageDto(
        "tx", Services.OPERATION, Set.of("1", "2"), "제목", "본문", Category.NOTICE, null, null, null);
  }

  private static RequestSendAllPushMessageDto sendAllRequest() {
    return new RequestSendAllPushMessageDto(
        "tx", Services.OPERATION, "제목", "본문", Category.NOTICE, null, null, null);
  }

  private PushSuccessMessageDto captureWebhook() {
    ArgumentCaptor<PushSuccessMessageDto> captor =
        ArgumentCaptor.forClass(PushSuccessMessageDto.class);
    verify(webHookService).pushSuccessWebHook(captor.capture());
    return captor.getValue();
  }
}
