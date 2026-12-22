package com.ssafy.market.question.service;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.question.domain.NewQuestion;
import com.ssafy.market.question.domain.QuestionLock;
import com.ssafy.market.question.domain.QuestionRecord;
import com.ssafy.market.question.dto.request.QuestionPatchRequest;
import com.ssafy.market.question.dto.request.QuestionWriteRequest;
import com.ssafy.market.question.dto.response.QuestionCounts;
import com.ssafy.market.question.dto.response.QuestionPageResponse;
import com.ssafy.market.question.dto.response.QuestionResponse;
import com.ssafy.market.question.error.QuestionErrorCode;
import com.ssafy.market.question.mapper.QuestionMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QuestionService {
  private final QuestionMapper mapper;
  private final Clock clock;

  public QuestionPageResponse list(
      long memberId, String saleId, String status, Integer page, Integer size) {
    long sale = parseId(saleId, "sale_id");
    int pageNumber = page == null ? 1 : page;
    int pageSize = size == null ? 20 : size;
    if (pageNumber < 1) {
      throw invalid("page");
    }
    if (pageSize < 1 || pageSize > 100) {
      throw invalid("size");
    }
    if (status != null && !status.equals("WAITING") && !status.equals("ANSWERED")) {
      throw invalid("answer_status");
    }
    requireSale(sale);
    QuestionCounts counts = mapper.countMyQuestions(sale, memberId);
    List<QuestionRecord> rows =
        mapper.findMyQuestions(
            sale, memberId, status, pageSize + 1, (long) (pageNumber - 1) * pageSize);
    boolean next = rows.size() > pageSize;
    return new QuestionPageResponse(
        rows.stream().limit(pageSize).map(question -> response(question, true)).toList(),
        pageNumber,
        pageSize,
        next,
        counts);
  }

  public Object sellerDetail(long sellerId, String saleId, String questionId) {
    long sale = parseId(saleId, "sale_id");
    long id = parseId(questionId, "question_id");
    var deleted = mapper.findSellerDeletedQuestion(id, sale, sellerId);
    if (deleted.isPresent()) {
      var q = deleted.get();
      return new com.ssafy.market.question.dto.response.DeletedQuestionResponse(
          Long.toString(q.id()),
          Long.toString(q.authorId()),
          time(q.createdAt()),
          time(q.deletedAt()));
    }
    QuestionRecord q = load(id, sellerId, MemberRole.SELLER);
    if (q.saleId() != sale) {
      throw missing();
    }
    return response(q, false);
  }

  public QuestionResponse detail(AuthenticatedMember viewer, String questionId) {
    if (viewer.role() != MemberRole.MEMBER && viewer.role() != MemberRole.SELLER) {
      throw new ApiException(CommonErrorCode.FORBIDDEN);
    }
    return response(
        load(parseId(questionId, "question_id"), viewer.id(), viewer.role()),
        viewer.role() == MemberRole.MEMBER);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public QuestionResponse create(long memberId, String saleId, QuestionWriteRequest request) {
    long sale = parseId(saleId, "sale_id");
    String title = text(request.title(), "title", 100);
    String body = text(request.body(), "body", 1000);
    requireSale(sale);
    NewQuestion question = new NewQuestion(sale, memberId, title, body);
    changed(mapper.insertQuestion(question));
    return response(load(question.getId(), memberId, MemberRole.MEMBER), true);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public QuestionResponse update(long memberId, String questionId, QuestionPatchRequest request) {
    long id = parseId(questionId, "question_id");
    if (request.getTitle() == null && request.getBody() == null) {
      throw invalid("body");
    }
    String title = request.getTitle() == null ? null : text(request.getTitle(), "title", 100);
    String body = request.getBody() == null ? null : text(request.getBody(), "body", 1000);
    QuestionLock question = ownLocked(id, memberId);
    if (question.deletedAt() != null) {
      throw missing();
    }
    if (question.answerId() != null) {
      throw new ApiException(QuestionErrorCode.QUESTION_ALREADY_ANSWERED);
    }
    String newTitle = title == null ? question.title() : title;
    String newBody = body == null ? question.body() : body;
    if (!Objects.equals(newTitle, question.title()) || !Objects.equals(newBody, question.body())) {
      changed(mapper.updateQuestion(id, newTitle, newBody, LocalDateTime.now(clock)));
    }
    return response(load(id, memberId, MemberRole.MEMBER), true);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void delete(long memberId, String questionId) {
    long id = parseId(questionId, "question_id");
    QuestionLock question = ownLocked(id, memberId);
    if (question.deletedAt() != null) {
      return;
    }
    LocalDateTime now = LocalDateTime.now(clock);
    // All answer writers must acquire this same question lock before locking an answer (#125).
    if (question.answerId() != null) {
      mapper
          .lockCurrentAnswer(question.answerId(), id)
          .orElseThrow(() -> new ApiException(CommonErrorCode.STATE_CONFLICT));
      changed(mapper.deleteAnswer(question.answerId(), id, now));
    }
    changed(mapper.deleteQuestion(id, now));
  }

  private QuestionLock ownLocked(long id, long memberId) {
    QuestionLock question = mapper.lockQuestion(id).orElseThrow(QuestionService::missing);
    if (question.authorId() != memberId) {
      throw missing();
    }
    return question;
  }

  private QuestionRecord load(long id, long memberId, MemberRole role) {
    return mapper
        .findVisibleQuestion(id, memberId, role.name())
        .orElseThrow(QuestionService::missing);
  }

  private void requireSale(long saleId) {
    if (!mapper.saleExists(saleId)) {
      throw missing();
    }
  }

  private static ApiException missing() {
    return new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  private void changed(int count) {
    if (count != 1) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }
  }

  private long parseId(String raw, String field) {
    if (raw == null || !raw.matches("[1-9][0-9]*")) {
      throw invalid(field);
    }
    try {
      return Long.parseLong(raw);
    } catch (NumberFormatException ex) {
      throw invalid(field);
    }
  }

  private String text(String raw, String field, int max) {
    if (raw == null) {
      throw invalid(field);
    }
    String value = raw.strip();
    if (value.isBlank() || value.codePointCount(0, value.length()) > max) {
      throw invalid(field);
    }
    return value;
  }

  private ApiException invalid(String field) {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        "입력값을 확인해 주세요.",
        List.of(new FieldErrorItem(field, "INVALID_VALUE", "입력값의 형식과 범위를 확인해 주세요.")));
  }

  private QuestionResponse response(QuestionRecord question, boolean isAuthor) {
    QuestionResponse.Answer answer =
        question.answerId() == null
            ? null
            : new QuestionResponse.Answer(
                question.answerId().toString(),
                question.answerBody(),
                time(question.answerCreatedAt()),
                time(question.answerUpdatedAt()));
    return new QuestionResponse(
        Long.toString(question.id()),
        Long.toString(question.saleId()),
        new QuestionResponse.Author(Long.toString(question.authorId()), question.nickname()),
        question.title(),
        question.body(),
        answer == null ? "WAITING" : "ANSWERED",
        answer,
        time(question.createdAt()),
        time(question.updatedAt()),
        isAuthor && answer == null,
        isAuthor);
  }

  private String time(LocalDateTime time) {
    return time == null ? null : ServerTime.format(time.toInstant(ZoneOffset.UTC));
  }
}
