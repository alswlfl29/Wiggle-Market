package com.ssafy.market.message.service;

import com.ssafy.market.message.dto.response.ConversationMessageResponse;

public record MessageSendResult(ConversationMessageResponse message, boolean created) {}
