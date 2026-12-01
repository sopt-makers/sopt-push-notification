package com.sopt.push.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.sopt.push.enums.Category;
import com.sopt.push.enums.WebHookType;
import java.util.Set;

public record PushSuccessMessageDto(
    String id,
    String title,
    String content,
    Category category,
    WebHookType type,
    String deepLink,
    String webLink,
    Set<String> userIds,
    // 공식 공지 발송일 때만 값이 있다. 없으면 필드를 빼서 다른 서비스의 웹훅 본문은 그대로 둔다.
    @JsonInclude(JsonInclude.Include.NON_NULL) Long noticeId) {}
