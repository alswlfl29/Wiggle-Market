package com.ssafy.market.common.masking;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.common.crypto.AesGcmPiiCipher;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class PiiMaskingAndViewMapperTest {

  private AesGcmPiiCipher cipher;
  private PiiViewMapper viewMapper;
  private ObjectMapper objectMapper;

  @BeforeEach
  void setUp() {
    byte[] key = new byte[32];
    new SecureRandom().nextBytes(key);
    this.cipher = new AesGcmPiiCipher(Base64.getEncoder().encodeToString(key), true);
    this.viewMapper = new PiiViewMapper(cipher);
    this.objectMapper = new ObjectMapper();
  }

  @Test
  void masksBoundaryValuesForNamePhoneEmailBirthDateAndAddress() {
    assertThat(PiiMasker.maskName(null)).isNull();
    assertThat(PiiMasker.maskName("   ")).isNull();
    assertThat(PiiMasker.maskName("김")).isEqualTo("*");
    assertThat(PiiMasker.maskName("김예")).isEqualTo("김*");
    assertThat(PiiMasker.maskName("김예시")).isEqualTo("김*시");
    assertThat(PiiMasker.maskName("남궁예시")).isEqualTo("남**시");

    assertThat(PiiMasker.maskPhone(null)).isNull();
    assertThat(PiiMasker.maskPhone("   ")).isNull();
    assertThat(PiiMasker.maskPhone("01012345678")).isEqualTo("010-****-5678");
    assertThat(PiiMasker.maskPhone("010-1234-5678")).isEqualTo("010-****-5678");
    assertThat(PiiMasker.maskPhone("0212345678")).isEqualTo("02-****-5678");
    assertThat(PiiMasker.maskPhone("0311234567")).isEqualTo("031-***-4567");
    assertThat(PiiMasker.maskPhone("021234567")).isEqualTo("02-***-4567");
    assertThat(PiiMasker.maskPhone("1234")).isEqualTo("****");

    assertThat(PiiMasker.maskEmail(null)).isNull();
    assertThat(PiiMasker.maskEmail("a@example.com")).isEqualTo("*@example.com");
    assertThat(PiiMasker.maskEmail("ab@example.com")).isEqualTo("a*@example.com");
    assertThat(PiiMasker.maskEmail("parent@example.com")).isEqualTo("pa****@example.com");

    assertThat(PiiMasker.maskBirthDate((String) null)).isNull();
    assertThat(PiiMasker.maskBirthDate("1990-01-01")).isEqualTo("1990-**-**");
    assertThat(PiiMasker.maskBirthDate(LocalDate.of(1990, 1, 1))).isEqualTo("1990-**-**");
    assertThat(PiiMasker.maskBirthDate("900101")).isEqualTo("****-**-**");

    assertThat(PiiMasker.maskRoadAddress(null)).isNull();
    assertThat(PiiMasker.maskRoadAddress("서울특별시 강남구 테헤란로 100")).isEqualTo("서울특별시 강남구 테헤란로 ***");
    assertThat(PiiMasker.maskRoadAddress("경기도 성남시 분당구 판교역로 235")).isEqualTo("경기도 성남시 분당구 판교역로 ***");
    assertThat(PiiMasker.maskRoadAddress("단독주소")).isEqualTo("***");

    assertThat(PiiMasker.maskDetailAddress(null)).isNull();
    assertThat(PiiMasker.maskDetailAddress("   ")).isNull();
    assertThat(PiiMasker.maskDetailAddress("101동 1001호")).isEqualTo("***");
  }

  @Test
  void memberSelfProfileMasksPhoneAndOmitsInternalIdentifiers() {
    MemberSelfProfileView view =
        viewMapper.toMemberSelfProfile(
            "7",
            "MEMBER",
            "김예시",
            "member@example.com",
            "01012345678",
            "육아친구",
            "https://example.com/images/profile-7.png",
            "역삼동");

    String json = objectMapper.writeValueAsString(view);

    assertThat(view.phone()).isEqualTo("010-****-5678");
    assertThat(json)
        .contains("\"phone\":\"010-****-5678\"")
        .contains("\"region\":\"역삼동\"")
        .doesNotContain("01012345678")
        .doesNotContain("naver_subject");
    assertThat(view.toString())
        .doesNotContain("김예시")
        .doesNotContain("member@example.com")
        .doesNotContain("01012345678");
  }

  @Test
  void orderAddressViewsExposePlaintextToBuyerAndMaskedOnlyToSeller() {
    String recipientNameEnc = cipher.encrypt("김예시");
    String phoneEnc = cipher.encrypt("01012345678");
    String roadAddressEnc = cipher.encrypt("서울특별시 강남구 테헤란로 100");
    String detailAddressEnc = cipher.encrypt("101동 1001호");
    String deliveryRequestEnc = cipher.encrypt("문 앞에 놓아 주세요.");

    BuyerOrderAddressView buyerView =
        viewMapper.toBuyerOrderAddress(
            recipientNameEnc,
            phoneEnc,
            "06236",
            roadAddressEnc,
            detailAddressEnc,
            deliveryRequestEnc);

    assertThat(buyerView.recipientName()).isEqualTo("김예시");
    assertThat(buyerView.phone()).isEqualTo("01012345678");
    assertThat(buyerView.postalCode()).isEqualTo("06236");
    assertThat(buyerView.roadAddress()).isEqualTo("서울특별시 강남구 테헤란로 100");
    assertThat(buyerView.detailAddress()).isEqualTo("101동 1001호");
    assertThat(buyerView.deliveryRequest()).isEqualTo("문 앞에 놓아 주세요.");
    assertThat(buyerView.toString())
        .doesNotContain("김예시")
        .doesNotContain("01012345678")
        .doesNotContain("06236")
        .doesNotContain("테헤란로 100")
        .doesNotContain("101동 1001호")
        .doesNotContain("문 앞에 놓아 주세요.");

    SellerMaskedRecipientView sellerView =
        viewMapper.toSellerMaskedRecipient(
            recipientNameEnc, phoneEnc, "서울특별시 강남구 역삼동", roadAddressEnc, detailAddressEnc);

    String sellerJson = objectMapper.writeValueAsString(sellerView);

    assertThat(sellerView.name()).isEqualTo("김*시");
    assertThat(sellerView.phone()).isEqualTo("010-****-5678");
    assertThat(sellerView.regionPath()).isEqualTo("서울특별시 강남구 역삼동");
    assertThat(sellerView.roadAddressMasked()).isEqualTo("서울특별시 강남구 테헤란로 ***");
    assertThat(sellerView.detailAddressMasked()).isEqualTo("***");
    assertThat(sellerJson)
        .doesNotContain("김예시")
        .doesNotContain("01012345678")
        .doesNotContain("06236")
        .doesNotContain("테헤란로 100")
        .doesNotContain("101동 1001호")
        .doesNotContain("문 앞에 놓아 주세요.")
        .doesNotContain("delivery_request")
        .doesNotContain("postal_code");

    SellerMaskedRecipientView derivedSellerView =
        viewMapper.toSellerMaskedRecipient(
            recipientNameEnc,
            phoneEnc,
            cipher.encrypt("서울특별시 강남구 테헤란로 100 (역삼동, 테스트빌딩)"),
            detailAddressEnc);
    assertThat(derivedSellerView.name()).isEqualTo("김*시");
    assertThat(derivedSellerView.phone()).isEqualTo("010-****-5678");
    assertThat(derivedSellerView.regionPath()).isEqualTo("서울특별시 강남구 역삼동");
    assertThat(derivedSellerView.roadAddressMasked()).isEqualTo("서울특별시 강남구 테헤란로 ***");
    assertThat(derivedSellerView.detailAddressMasked()).isEqualTo("***");
    assertThat(PiiMasker.extractRegionPath("서울특별시 강남구 테헤란로 100")).isEqualTo("서울특별시 강남구");
    assertThat(PiiMasker.extractRegionPath("경기도 성남시 분당구 판교역로 235 (삼평동)"))
        .isEqualTo("경기도 성남시 분당구 삼평동");
    assertThat(PiiMasker.extractRegionPath("서울특별시 강남구 역삼동 123-45")).isEqualTo("서울특별시 강남구 역삼동");
    assertThat(PiiMasker.extractRegionPath("테헤란로 100")).isNull();
    assertThat(PiiMasker.extractRegionPath("   ")).isNull();
    assertThat(PiiMasker.extractRegionPath(null)).isNull();
  }

  @Test
  void sellerViewsSeparatePublicSelfAndAdminAllowedScopes() {
    String birthDateEnc = cipher.encrypt("1990-01-01");
    String roadAddressEnc = cipher.encrypt("서울특별시 강남구 테헤란로 100");
    String detailAddressEnc = cipher.encrypt("2층");

    PublicSellerProfileView publicView =
        viewMapper.toPublicSellerProfile(
            "20",
            "꼬물 장난감 상점",
            "아이의 즐거운 놀이를 위한 장난감 상점입니다.",
            "0212345678",
            "https://example.com/store/20");
    String publicJson = objectMapper.writeValueAsString(publicView);
    assertThat(publicJson)
        .contains("\"display_name\":\"꼬물 장난감 상점\"")
        .doesNotContain("이예시")
        .doesNotContain("1990-01-01")
        .doesNotContain("테헤란로")
        .doesNotContain("legal_name")
        .doesNotContain("birth_date");

    SellerSelfProfileView selfView =
        viewMapper.toSellerSelfProfile(
            "20",
            "꼬물 장난감 상점",
            "아이의 즐거운 놀이를 위한 장난감 상점입니다.",
            "0212345678",
            "https://example.com/store/20",
            "이예시",
            birthDateEnc,
            "06236",
            roadAddressEnc,
            detailAddressEnc,
            "2026-12-14T01:00:00.000000Z",
            "2026-12-14T01:00:00.000000Z");
    String selfJson = objectMapper.writeValueAsString(selfView);
    assertThat(selfView.birthDateMasked()).isEqualTo("1990-**-**");
    assertThat(selfView.roadAddress()).isEqualTo("서울특별시 강남구 테헤란로 100");
    assertThat(selfJson).doesNotContain("1990-01-01");
    assertThat(selfView.toString())
        .doesNotContain("이예시")
        .doesNotContain("1990-01-01")
        .doesNotContain("테헤란로 100")
        .doesNotContain("2층");

    AdminSellerProfileView adminView =
        viewMapper.toAdminSellerProfile(
            "20",
            "꼬물 장난감 상점",
            "이예시",
            birthDateEnc,
            "06236",
            roadAddressEnc,
            detailAddressEnc,
            "0212345678",
            "https://example.com/store/20",
            "2026-12-14T01:00:00.000000Z",
            "2026-12-14T01:00:00.000000Z");
    String adminJson = objectMapper.writeValueAsString(adminView);
    assertThat(adminView.legalNameMasked()).isEqualTo("이*시");
    assertThat(adminView.birthDateMasked()).isEqualTo("1990-**-**");
    assertThat(adminView.roadAddressMasked()).isEqualTo("서울특별시 강남구 테헤란로 ***");
    assertThat(adminView.detailAddressMasked()).isEqualTo("***");
    assertThat(adminJson)
        .doesNotContain("이예시")
        .doesNotContain("1990-01-01")
        .doesNotContain("테헤란로 100")
        .doesNotContain("2층")
        .doesNotContain("seller_type");
  }
}
