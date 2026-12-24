package com.sopt.push.common;

import java.time.format.DateTimeFormatter;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class Constants {

  public static final String DEFAULT = "default";

  public static final String USER_PREFIX = "u#";
  public static final String TOKEN_PREFIX = "d#";
  public static final String HISTORY_PREFIX = "h#";
  public static final String SEPARATOR = "#";

  public static final String USER_ENTITY = "user";
  public static final String DEVICE_TOKEN_ENTITY = "deviceToken";
  public static final String HISTORY_ENTITY = "history";

  public static final String JSON = "json";
  public static final String DETAIL = "detail";

  public static final String GCM = "GCM";
  public static final String APNS = "APNS";

  public static final String TITLE = "title";
  public static final String CATEGORY = "category";
  public static final String ID = "id";
  public static final String SEND_AT = "sendAt";

  public static final String BODY = "body";
  public static final String ALERT = "alert";
  public static final String APS = "aps";

  public static final String CONTENT = "content";
  public static final String WEB_LINK = "webLink";
  public static final String DEEP_LINK = "deepLink";
  public static final String DATA = "data";
  public static final String TOKEN = "Token";

  public static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
  public static final String HEADER_CONTENT_TYPE = "Content-Type";
  public static final String HEADER_API_KEY = "X-Api-Key";
  public static final String HEADER_SERVICE_NAME = "X-Service-Name";
  public static final String MEDIA_TYPE_APPLICATION_JSON = "application/json";

  public static final String HEADER_ACTION = "action";
  public static final String HEADER_PLATFORM = "platform";
  public static final String HEADER_TRANSACTION_ID = "transactionId";
  public static final String HEADER_SERVICE = "service";

  public static final String HTTPS = "https";
  public static final String HTTP_METHOD_PATCH = "PATCH";
  public static final String HTTP_METHOD_POST = "POST";
  public static final String URL_PATH_FORMAT_ID = "%s/%s";
  public static final String URL_PATH_FORMAT_FAILURE = "%s/%s/failure";

  /** 웹훅을 받는 서버가 API 키를 찾는 이름(makers security.api.keys의 키 이름). */
  public static final String WEBHOOK_SERVICE_NAME = "push";

  public static final String SYSTEM_NAME_APP_SERVER = "APP SERVER";
  public static final String SYSTEM_NAME_OPERATION_SERVER = "OPERATION SERVER";
  public static final String TIME_ZONE_KST = "Asia/Seoul";

  public static final int HTTP_CLIENT_CONNECT_TIMEOUT_SECONDS = 10;
  public static final int HTTP_REQUEST_TIMEOUT_SECONDS = 5;
  public static final int SSM_API_CALL_TIMEOUT_SECONDS = 3;
  public static final String SNS_PROTOCOL_APPLICATION = "application";
}
