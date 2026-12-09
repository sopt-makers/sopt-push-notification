package com.sopt.push.lambda;

import static com.sopt.push.common.Constants.DETAIL;
import static com.sopt.push.util.ValidationUtil.validateDto;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sopt.push.common.BusinessException;
import com.sopt.push.common.ErrorMessage;
import com.sopt.push.config.AppFactory;
import com.sopt.push.config.ObjectMapperConfig;
import com.sopt.push.dto.CustomEventDetailDto;
import com.sopt.push.dto.RequestSendAllPushMessageDto;
import com.sopt.push.dto.RequestSendPushMessageDto;
import com.sopt.push.enums.Actions;
import com.sopt.push.service.SendPushFacade;
import com.sopt.push.service.WebHookService;
import java.util.Map;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class EventBridgeHandler implements RequestHandler<Map<String, Object>, String> {

  static final String PROCESSED = "EventBridge processed";
  static final String FAILED = "EventBridge failed";

  private final SendPushFacade sendPushFacade;
  private final WebHookService webHookService;
  private final ObjectMapper mapper;

  public EventBridgeHandler() {
    this(AppFactory.getInstance());
  }

  EventBridgeHandler(AppFactory factory) {
    this(factory.sendPushFacade(), factory.webHookService());
  }

  EventBridgeHandler(SendPushFacade sendPushFacade, WebHookService webHookService) {
    this.sendPushFacade = sendPushFacade;
    this.webHookService = webHookService;
    this.mapper = ObjectMapperConfig.getObjectMapper();
  }

  /**
   * 예약 발송을 실행하고 결과를 operation 서버에 알린다. 성공이면 성공 콜백, 실패면 실패 콜백을 보낸다.
   *
   * <p>실패: 토큰이 있는 대상 0명, 전원 발송 실패, 처리 중 예외(입력 오류, 전체 발송 실패, 앱 서버 웹훅 실패). 일부만 실패(PARTIAL_SUCCESS)는
   * 성공이다. 웹훅 실패는 푸시가 나갔어도 알림함에서 열 수 없어 운영진이 다시 보내야 하므로 실패로 본다.
   *
   * <p>콜백 자체가 실패하면 로그만 남긴다. 성공 콜백이 실패했다고 실패 콜백을 보내지는 않는다(푸시는 나갔다).
   */
  @Override
  public String handleRequest(Map<String, Object> event, Context context) {
    CustomEventDetailDto detail;
    try {
      detail = extractDetail(event);
    } catch (Exception ex) {
      log.error("EventBridge error: {}", ex.getMessage());
      return FAILED;
    }
    String alarmId = Objects.isNull(detail.header()) ? null : detail.header().alarmId();

    boolean sent;
    try {
      sent = send(detail);
    } catch (Exception ex) {
      log.error("EventBridge error: alarmId={} {}", alarmId, ex.getMessage());
      sent = false;
    }

    if (sent) {
      notifyOperation(() -> webHookService.scheduleSuccessWebHook(alarmId), alarmId, "success");
      return PROCESSED;
    }
    log.error("Scheduled push failed. alarmId={}", alarmId);
    notifyOperation(() -> webHookService.scheduleFailureWebHook(alarmId), alarmId, "failure");
    return FAILED;
  }

  private boolean send(CustomEventDetailDto detail) {
    Actions action = detail.header().action();
    return switch (action) {
      case SEND -> handleSend(detail);
      case SEND_ALL -> handleSendAll(detail);
      default -> throw new BusinessException(ErrorMessage.INVALID_REQUEST);
    };
  }

  private void notifyOperation(Runnable callback, String alarmId, String result) {
    try {
      callback.run();
    } catch (Exception ex) {
      log.error("Schedule {} callback failed. alarmId={} {}", result, alarmId, ex.getMessage());
    }
  }

  private CustomEventDetailDto extractDetail(Map<String, Object> event) {
    Object detailObject = event.get(DETAIL);
    if (!(detailObject instanceof Map)) {
      throw new BusinessException(ErrorMessage.INVALID_REQUEST, "Event detail missing.");
    }

    return mapper.convertValue(detailObject, CustomEventDetailDto.class);
  }

  private boolean handleSend(CustomEventDetailDto detail) {
    RequestSendPushMessageDto body =
        mapper.convertValue(detail.body(), RequestSendPushMessageDto.class);

    RequestSendPushMessageDto finalDto =
        new RequestSendPushMessageDto(
            detail.header().transactionId(),
            detail.header().service(),
            body.userIds(),
            body.title(),
            body.content(),
            body.category(),
            body.deepLink(),
            body.webLink(),
            body.noticeId());

    validateDto(finalDto);
    return sendPushFacade.sendPush(finalDto);
  }

  private boolean handleSendAll(CustomEventDetailDto detail) {

    RequestSendAllPushMessageDto body =
        mapper.convertValue(detail.body(), RequestSendAllPushMessageDto.class);

    RequestSendAllPushMessageDto finalDto =
        new RequestSendAllPushMessageDto(
            detail.header().transactionId(),
            detail.header().service(),
            body.title(),
            body.content(),
            body.category(),
            body.deepLink(),
            body.webLink(),
            body.noticeId());

    validateDto(finalDto);
    return sendPushFacade.sendPushAll(finalDto);
  }
}
