package com.sopt.push.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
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

  private PushSuccessMessageDto captureWebhook() {
    ArgumentCaptor<PushSuccessMessageDto> captor =
        ArgumentCaptor.forClass(PushSuccessMessageDto.class);
    verify(webHookService).pushSuccessWebHook(captor.capture());
    return captor.getValue();
  }
}
