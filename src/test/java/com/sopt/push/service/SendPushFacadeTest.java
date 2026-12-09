package com.sopt.push.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
            org.mockito.ArgumentMatchers.eq("arn1"),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any()))
        .thenReturn("sns-id");
    when(notificationService.platformPush(
            org.mockito.ArgumentMatchers.eq("arn2"),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any()))
        .thenThrow(new com.sopt.push.common.ExternalException("fail", null));

    assertTrue(sendPushFacade.sendPush(sendRequest()));
  }

  @Test
  @DisplayName("대상 발송: 전원 실패하면 false이고 웹훅을 보내지 않는다")
  void sendReturnsFalseWhenAllFailed() {
    when(userService.findTokenByUserIds(anySet()))
        .thenReturn(Set.of(new UserTokenInfoDto("1", "token", "arn", Platform.ANDROID, null)));
    when(notificationService.platformPush(any(), any(), any(), any(), any(), any(), any(), any()))
        .thenThrow(new com.sopt.push.common.ExternalException("fail", null));

    assertFalse(sendPushFacade.sendPush(sendRequest()));
    verify(webHookService, org.mockito.Mockito.never()).pushSuccessWebHook(any());
  }

  @Test
  @DisplayName("대상 발송: 토큰이 있는 대상이 없으면 false")
  void sendReturnsFalseWhenNoTokens() {
    when(userService.findTokenByUserIds(anySet())).thenReturn(Set.of());

    assertFalse(sendPushFacade.sendPush(sendRequest()));
  }

  @Test
  @DisplayName("전체 발송: 앱 서버 웹훅이 실패하면 예외 없이 false")
  void sendAllReturnsFalseWhenWebhookFailed() {
    when(notificationService.allTopicPush(any(), any(), any(), any(), any(), any()))
        .thenReturn("sns-id");
    doThrow(new com.sopt.push.common.ExternalException("APP SERVER webhook failed", null))
        .when(webHookService)
        .pushSuccessWebHook(any());

    assertFalse(sendPushFacade.sendPushAll(sendAllRequest()));
  }

  @Test
  @DisplayName("전체 발송: 웹훅까지 성공하면 true")
  void sendAllReturnsTrueWhenWebhookSucceeded() {
    when(notificationService.allTopicPush(any(), any(), any(), any(), any(), any()))
        .thenReturn("sns-id");

    assertTrue(sendPushFacade.sendPushAll(sendAllRequest()));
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
