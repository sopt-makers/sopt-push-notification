package com.sopt.push.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sopt.push.config.ObjectMapperConfig;
import com.sopt.push.enums.Category;
import com.sopt.push.enums.WebHookType;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OfficialNoticePayloadTest {

  private final ObjectMapper mapper = ObjectMapperConfig.getObjectMapper();

  @Test
  @DisplayName("공식 공지 요청의 카테고리와 공지 ID를 읽는다")
  void readsOfficialNoticeCategoryAndNoticeId() {
    Map<String, Object> body =
        Map.of("title", "제목", "content", "본문", "category", "OFFICIAL_NOTICE", "noticeId", 7);

    RequestSendAllPushMessageDto dto =
        mapper.convertValue(body, RequestSendAllPushMessageDto.class);

    assertEquals(Category.OFFICIAL_NOTICE, dto.category());
    assertEquals(7L, dto.noticeId());
  }

  @Test
  @DisplayName("공지 ID가 없는 기존 요청도 그대로 읽는다")
  void readsExistingRequestWithoutNoticeId() {
    Map<String, Object> body =
        Map.of("userIds", Set.of("1"), "title", "제목", "content", "본문", "category", "NEWS");

    RequestSendPushMessageDto dto = mapper.convertValue(body, RequestSendPushMessageDto.class);

    assertEquals(Category.NEWS, dto.category());
    assertNull(dto.noticeId());
  }

  @Test
  @DisplayName("웹훅 본문에는 공지 ID가 있을 때만 싣는다")
  void includesNoticeIdInWebhookOnlyWhenPresent() throws Exception {
    String withNotice = mapper.writeValueAsString(successMessage(Category.OFFICIAL_NOTICE, 7L));
    String withoutNotice = mapper.writeValueAsString(successMessage(Category.NEWS, null));

    assertTrue(withNotice.contains("\"noticeId\":7"));
    assertTrue(withNotice.contains("\"category\":\"OFFICIAL_NOTICE\""));
    assertFalse(withoutNotice.contains("noticeId"));
  }

  private static PushSuccessMessageDto successMessage(Category category, Long noticeId) {
    return new PushSuccessMessageDto(
        "id", "제목", "본문", category, WebHookType.SEND_ALL, null, null, Set.of("ALL"), noticeId);
  }
}
