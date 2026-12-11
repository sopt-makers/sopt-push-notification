package com.sopt.push.common;

/**
 * 푸시는 나갔는데 앱 서버 웹훅(알림함 등록)이 실패했을 때. 즉시 발송은 지금처럼 이 예외로 실패 응답을 주고, 예약 발송(EventBridge)은 푸시가 나갔으므로 성공으로
 * 본다(실패로 알리면 운영진이 다시 보내 중복 푸시가 나간다).
 */
public class AppServerWebHookException extends ExternalException {

  public AppServerWebHookException(String message, Throwable cause) {
    super(message, cause);
  }
}
