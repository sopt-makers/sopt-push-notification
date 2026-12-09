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
   * 대상 발송.
   *
   * @return 한 명 이상에게 보냈으면 true(일부만 성공해도 true). 토큰이 있는 대상이 없거나 전원 실패하면 false. 앱 서버 웹훅(알림함 등록)이 실패하면
   *     지금처럼 예외를 던진다. 즉시 발송(API Gateway)은 반환값을 쓰지 않고, 예약 발송(EventBridge)은 false·예외를 실패 콜백으로 알린다.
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

    if (notificationStatus != NotificationStatus.FAIL) {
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
    }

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
    return notificationStatus != NotificationStatus.FAIL;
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
      endpointFacade.clean(userTokenInfoDto);

    } catch (ExternalException ex) {
      log.error("Push failed for user={} err={}", userTokenInfoDto.userId(), ex.getMessage());
    }
    return null;
  }

  /**
   * 전체 발송(토픽). 토픽 발송이 실패하면 지금처럼 예외를 던진다.
   *
   * @return 앱 서버 웹훅(알림함 등록)까지 성공했으면 true. 웹훅이 실패하면 푸시는 나갔어도 false다(알림함에서 공지를 열 수 없어 다시 보내야 한다). 웹훅
   *     실패는 지금처럼 예외를 던지지 않으므로 즉시 발송(API Gateway)의 동작은 그대로다.
   */
  public boolean sendPushAll(RequestSendAllPushMessageDto dto) {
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

    boolean webhookSucceeded = false;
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
      webhookSucceeded = true;
    } catch (Exception e) {
      log.warn("Failed to send webhook for successful push. messageId: {}", messageId, e);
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
    return webhookSucceeded;
  }
}
