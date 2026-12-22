package com.sopt.push.service;

import com.sopt.push.common.ExternalException;
import com.sopt.push.common.InvalidEndpointException;
import com.sopt.push.dto.CreateHistoryDto;
import com.sopt.push.dto.PushContext;
import com.sopt.push.dto.PushSuccessMessageDto;
import com.sopt.push.dto.RequestSendAllPushMessageDto;
import com.sopt.push.dto.RequestSendPushMessageDto;
import com.sopt.push.dto.UserTokenInfoDto;
import com.sopt.push.enums.Actions;
import com.sopt.push.enums.NotificationStatus;
import com.sopt.push.enums.NotificationType;
import com.sopt.push.enums.User;
import com.sopt.push.enums.WebHookType;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class SendPushFacade {

  private final NotificationService notificationService;
  private final WebHookService webHookService;
  private final HistoryService historyService;
  private final UserService userService;
  private final DeviceTokenService deviceTokenService;
  private final EndpointFacade endpointFacade;

  public SendPushFacade(
      NotificationService notificationService,
      WebHookService webHookService,
      HistoryService historyService,
      UserService userService,
      DeviceTokenService deviceTokenService,
      EndpointFacade endpointFacade) {
    this.notificationService = notificationService;
    this.webHookService = webHookService;
    this.historyService = historyService;
    this.userService = userService;
    this.deviceTokenService = deviceTokenService;
    this.endpointFacade = endpointFacade;
  }

  /**
   * 대상 발송. 푸시가 나간 뒤의 앱 서버 웹훅(알림함 등록)·발송 기록 실패는 로그만 남긴다(전체 발송과 같은 처리). 실패로 응답하면 호출한 쪽이 다시 보내 같은 푸시가
   * 두 번 나간다.
   *
   * @return 한 명 이상에게 보냈으면 true(일부만 성공해도 true). 토큰이 있는 대상이 없거나 전원 실패하면 false.
   */
  public boolean sendPush(RequestSendPushMessageDto dto) {

    PushContext pushContext = PushContext.from(dto);
    final Set<String> userIds = dto.userIds();

    Set<UserTokenInfoDto> users = userService.findTokenByUserIds(userIds);
    if (users.isEmpty()) {
      log.warn("No users found for push.");
      return false;
    }

    final String messageId = UUID.randomUUID().toString();
    Set<String> snsMessageIds = new HashSet<>();

    for (UserTokenInfoDto userTokenInfoDto : users) {
      String snsId = sendToUser(userTokenInfoDto, pushContext, messageId);
      if (snsId != null) {
        snsMessageIds.add(snsId);
      }
    }

    NotificationStatus notificationStatus;

    if (snsMessageIds.isEmpty()) {
      notificationStatus = NotificationStatus.FAIL;
    } else if (snsMessageIds.size() < users.size()) {
      notificationStatus = NotificationStatus.PARTIAL_SUCCESS;
    } else {
      notificationStatus = NotificationStatus.SUCCESS;
    }

    // 발송 기록을 웹훅보다 먼저 남긴다. 웹훅이 실패해도 나간 기록은 있어야 한다.
    createSendHistory(pushContext, notificationStatus, userIds, messageId, snsMessageIds);

    if (notificationStatus == NotificationStatus.FAIL) {
      return false;
    }
    try {
      PushSuccessMessageDto pushSuccessMessageDto =
          new PushSuccessMessageDto(
              messageId,
              pushContext.title(),
              pushContext.content(),
              pushContext.category(),
              WebHookType.SEND,
              pushContext.deepLink(),
              pushContext.webLink(),
              userIds,
              pushContext.noticeId());
      webHookService.pushSuccessWebHook(pushSuccessMessageDto);
    } catch (Exception e) {
      log.error("Failed to send webhook for successful push. messageId: {}", messageId, e);
    }
    return true;
  }

  /** 발송 기록 저장이 실패해도 이미 나간 발송을 실패로 만들지 않는다(전체 발송과 같은 처리). */
  private void createSendHistory(
      PushContext pushContext,
      NotificationStatus notificationStatus,
      Set<String> userIds,
      String messageId,
      Set<String> snsMessageIds) {
    try {
      CreateHistoryDto createHistoryDto =
          new CreateHistoryDto(
              pushContext.transactionId(),
              pushContext.title(),
              pushContext.content(),
              pushContext.webLink(),
              pushContext.deepLink(),
              NotificationType.PUSH.getValue(),
              pushContext.service().getValue(),
              notificationStatus.getValue(),
              Actions.SEND.getValue(),
              null,
              null,
              pushContext.category(),
              userIds,
              messageId,
              snsMessageIds,
              null,
              null);
      historyService.createLog(createHistoryDto);
    } catch (Exception e) {
      log.error("Failed to create history log. messageId: {}", messageId, e);
    }
  }

  private String sendToUser(
      UserTokenInfoDto userTokenInfoDto, PushContext pushContext, String messageId) {
    try {
      return notificationService.platformPush(
          userTokenInfoDto.endpointArn(),
          pushContext.title(),
          pushContext.content(),
          pushContext.webLink(),
          pushContext.deepLink(),
          pushContext.category(),
          messageId,
          userTokenInfoDto.platform());

    } catch (InvalidEndpointException ex) {
      cleanInvalidToken(userTokenInfoDto);

    } catch (ExternalException ex) {
      log.error("Push failed for user={} err={}", userTokenInfoDto.userId(), ex.getMessage());
    }
    return null;
  }

  /**
   * 무효 토큰 정리가 실패해도 다른 대상의 발송은 계속한다. 여기서 예외가 올라가면 반복이 끊겨 남은 대상이 못 받고, 이미 받은 사람이 있어도 발송 실패로 판정된다.
   * 정리하지 못한 토큰은 다음 발송 때 다시 무효로 걸려 그때 정리한다.
   */
  private void cleanInvalidToken(UserTokenInfoDto userTokenInfoDto) {
    try {
      endpointFacade.clean(userTokenInfoDto);
    } catch (Exception e) {
      log.error("Failed to clean invalid token. user={}", userTokenInfoDto.userId(), e);
    }
  }

  /** 전체 발송(토픽). 토픽 발송이 실패하면 예외를 던진다. 토픽 발송 뒤의 앱 서버 웹훅·발송 기록 실패는 로그만 남긴다(푸시는 나갔다). */
  public void sendPushAll(RequestSendAllPushMessageDto dto) {
    PushContext pushContext = PushContext.from(dto);
    final String messageId = UUID.randomUUID().toString();
    String actualSnsMessageId;
    try {
      actualSnsMessageId =
          notificationService.allTopicPush(
              pushContext.title(),
              pushContext.content(),
              pushContext.category(),
              pushContext.webLink(),
              pushContext.deepLink(),
              messageId);
    } catch (Exception e) {
      String errorMessage = String.format("Send Push All error: %s", e.getMessage());
      log.error(errorMessage, e);
      throw new ExternalException(errorMessage, e);
    }

    try {
      PushSuccessMessageDto pushSuccessMessageDto =
          new PushSuccessMessageDto(
              messageId,
              pushContext.title(),
              pushContext.content(),
              pushContext.category(),
              WebHookType.SEND_ALL,
              pushContext.deepLink(),
              pushContext.webLink(),
              Set.of(User.ALL.getValue()),
              pushContext.noticeId());
      webHookService.pushSuccessWebHook(pushSuccessMessageDto);
    } catch (Exception e) {
      log.error("Failed to send webhook for successful push. messageId: {}", messageId, e);
    }

    try {
      CreateHistoryDto createHistoryDto =
          new CreateHistoryDto(
              pushContext.transactionId(),
              pushContext.title(),
              pushContext.content(),
              pushContext.webLink(),
              pushContext.deepLink(),
              NotificationType.PUSH.getValue(),
              pushContext.service().getValue(),
              NotificationStatus.SUCCESS.getValue(),
              Actions.SEND_ALL.getValue(),
              null,
              null,
              pushContext.category(),
              Set.of(User.ALL.getValue()),
              messageId,
              Set.of(actualSnsMessageId),
              null,
              null);
      historyService.createLog(createHistoryDto);
    } catch (Exception e) {
      log.warn("Failed to create history log for successful push. messageId: {}", messageId, e);
    }
  }
}
