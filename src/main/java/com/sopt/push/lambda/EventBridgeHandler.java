package com.sopt.push.lambda;

import static com.sopt.push.common.Constants.DETAIL;
import static com.sopt.push.util.ValidationUtil.validateDto;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sopt.push.common.AppServerWebHookException;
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
  private static final String HEADER = "header";
  private static final String ALARM_ID = "alarmId";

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
   * 예약 발송을 실행하고 결과를 operation 서버에 알린다. 푸시가 한 명에게라도 나갔으면 성공 콜백, 아무에게도 안 나갔으면 실패 콜백을 보낸다.
   *
   * <p>실패: 토큰이 있는 대상 0명, 전원 발송 실패, 입력 오류, 전체 발송(토픽) 실패. 성공: 일부만 실패(PARTIAL_SUCCESS), 푸시는 나갔지만 앱 서버
   * 웹훅(알림함 등록)이나 발송 기록이 실패한 경우. 나간 발송을 실패로 알리면 운영진이 다시 보내 같은 푸시가 두 번 나간다. 웹훅 실패는 에러 로그로 남긴다.
   *
   * <p>콜백 자체가 실패하면 로그만 남긴다. 성공 콜백이 실패했다고 실패 콜백을 보내지는 않는다. detail·header에 알림 ID가 없으면 발송도 콜백도 하지 않는다.
   * 알림 ID가 있으면 나머지 변환(action·service 등)이 실패해도 실패 콜백을 보낸다. Lambda 타임아웃이면 콜백이 가지 않는다(재시도는
   * template.yaml에서 0회로 막는다).
   */
  @Override
  public String handleRequest(Map<String, Object> event, Context context) {
    // 알림 ID는 detail 변환 전에 원본에서 꺼낸다. action·service 값이 잘못돼 변환이 실패해도 실패 콜백은 보내야 한다.
    String alarmId = extractAlarmId(event);
    if (Objects.isNull(alarmId)) {
      log.error("EventBridge error: alarmId missing, skip push");
      return FAILED;
    }

    boolean sent;
    try {
      sent = send(extractDetail(event));
    } catch (AppServerWebHookException ex) {
      log.error("Scheduled push sent but app server webhook failed. alarmId={}", alarmId, ex);
      sent = true;
    } catch (Exception ex) {
      log.error("EventBridge error: alarmId={}", alarmId, ex);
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
      log.error("Schedule {} callback failed. alarmId={}", result, alarmId, ex);
    }
  }

  private static String extractAlarmId(Map<String, Object> event) {
    if (event.get(DETAIL) instanceof Map<?, ?> detail
        && detail.get(HEADER) instanceof Map<?, ?> header
        && Objects.nonNull(header.get(ALARM_ID))) {
      String alarmId = String.valueOf(header.get(ALARM_ID));
      return alarmId.isBlank() ? null : alarmId;
    }
    return null;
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
    sendPushFacade.sendPushAll(finalDto);
    return true;
  }
}
