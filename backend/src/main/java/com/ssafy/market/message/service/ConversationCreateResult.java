package com.ssafy.market.message.service;

import com.ssafy.market.message.dto.response.ConversationDetailResponse;

public record ConversationCreateResult(ConversationDetailResponse detail, boolean created) {}
