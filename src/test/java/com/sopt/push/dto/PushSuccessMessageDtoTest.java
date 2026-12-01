package com.sopt.push.dto;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sopt.push.config.ObjectMapperConfig;
import com.sopt.push.enums.Category;
import com.sopt.push.enums.WebHookType;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 앱 서버로 보내는 웹훅 본문. 다른 서비스(크루·플레이그라운드)의 본문이 바뀌지 않아야 한다. */
class PushSuccessMessageDtoTest {

  private final ObjectMapper mapper = ObjectMapperConfig.getObjectMapper();

  @Test
  @DisplayName("공식 공지 발송이면 웹훅 본문에 공지 ID를 싣는다")
  void includesNoticeIdWhenPresent() throws Exception {
    String json = mapper.writeValueAsString(successMessage(Category.OFFICIAL_NOTICE, 7L));

    assertTrue(json.contains("\"noticeId\":7"));
    assertTrue(json.contains("\"category\":\"OFFICIAL_NOTICE\""));
  }

  @Test
  @DisplayName("공지 ID가 없으면 웹훅 본문에 필드를 넣지 않는다")
  void omitsNoticeIdWhenAbsent() throws Exception {
    String json = mapper.writeValueAsString(successMessage(Category.NEWS, null));

    assertFalse(json.contains("noticeId"));
  }

  private static PushSuccessMessageDto successMessage(Category category, Long noticeId) {
    return new PushSuccessMessageDto(
        "id", "제목", "본문", category, WebHookType.SEND_ALL, null, null, Set.of("ALL"), noticeId);
  }
}
