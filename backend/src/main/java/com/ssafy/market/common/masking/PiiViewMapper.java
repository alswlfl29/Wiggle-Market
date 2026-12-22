package com.ssafy.market.common.masking;

import com.ssafy.market.common.crypto.PiiCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 암호화된 DB 필드와 원문 필드를 회원·업체·관리자 목적별 허용 범위 DTO로 투영한다. */
@Component
@RequiredArgsConstructor
public class PiiViewMapper {

  private final PiiCipher piiCipher;

  public MemberSelfProfileView toMemberSelfProfile(
      String id,
      String role,
      String name,
      String email,
      String phone,
      String nickname,
      String profileImageUrl,
      String region) {
    return new MemberSelfProfileView(
        id, role, name, email, PiiMasker.maskPhone(phone), nickname, profileImageUrl, region);
  }

  public BuyerOrderAddressView toBuyerOrderAddress(
      String recipientNameEnc,
      String phoneEnc,
      String postalCode,
      String roadAddressEnc,
      String detailAddressEnc,
      String deliveryRequestEnc) {
    return new BuyerOrderAddressView(
        piiCipher.decrypt(recipientNameEnc),
        piiCipher.decrypt(phoneEnc),
        postalCode,
        piiCipher.decrypt(roadAddressEnc),
        piiCipher.decrypt(detailAddressEnc),
        piiCipher.decrypt(deliveryRequestEnc));
  }

  public String maskRecipientName(String recipientNameEnc) {
    return PiiMasker.maskName(piiCipher.decrypt(recipientNameEnc));
  }

  public SellerMaskedRecipientView toSellerMaskedRecipient(
      String recipientNameEnc, String phoneEnc, String roadAddressEnc, String detailAddressEnc) {
    String roadAddress = piiCipher.decrypt(roadAddressEnc);
    return new SellerMaskedRecipientView(
        PiiMasker.maskName(piiCipher.decrypt(recipientNameEnc)),
        PiiMasker.maskPhone(piiCipher.decrypt(phoneEnc)),
        PiiMasker.extractRegionPath(roadAddress),
        PiiMasker.maskRoadAddress(roadAddress),
        PiiMasker.maskDetailAddress(piiCipher.decrypt(detailAddressEnc)));
  }

  public SellerMaskedRecipientView toSellerMaskedRecipient(
      String recipientNameEnc,
      String phoneEnc,
      String regionPath,
      String roadAddressEnc,
      String detailAddressEnc) {
    return new SellerMaskedRecipientView(
        PiiMasker.maskName(piiCipher.decrypt(recipientNameEnc)),
        PiiMasker.maskPhone(piiCipher.decrypt(phoneEnc)),
        regionPath,
        PiiMasker.maskRoadAddress(piiCipher.decrypt(roadAddressEnc)),
        PiiMasker.maskDetailAddress(piiCipher.decrypt(detailAddressEnc)));
  }

  public PublicSellerProfileView toPublicSellerProfile(
      String id, String displayName, String introduction, String customerPhone, String storeUrl) {
    return new PublicSellerProfileView(id, displayName, introduction, customerPhone, storeUrl);
  }

  public SellerSelfProfileView toSellerSelfProfile(
      String id,
      String displayName,
      String introduction,
      String customerPhone,
      String storeUrl,
      String legalName,
      String birthDateEnc,
      String postalCode,
      String roadAddressEnc,
      String detailAddressEnc,
      String createdAt,
      String updatedAt) {
    return new SellerSelfProfileView(
        id,
        displayName,
        introduction,
        customerPhone,
        storeUrl,
        legalName,
        PiiMasker.maskBirthDate(piiCipher.decrypt(birthDateEnc)),
        postalCode,
        piiCipher.decrypt(roadAddressEnc),
        piiCipher.decrypt(detailAddressEnc),
        createdAt,
        updatedAt);
  }

  public AdminSellerProfileView toAdminSellerProfile(
      String id,
      String displayName,
      String legalName,
      String birthDateEnc,
      String postalCode,
      String roadAddressEnc,
      String detailAddressEnc,
      String customerPhone,
      String storeUrl,
      String createdAt,
      String updatedAt) {
    return new AdminSellerProfileView(
        id,
        displayName,
        PiiMasker.maskName(legalName),
        PiiMasker.maskBirthDate(piiCipher.decrypt(birthDateEnc)),
        postalCode,
        PiiMasker.maskRoadAddress(piiCipher.decrypt(roadAddressEnc)),
        PiiMasker.maskDetailAddress(piiCipher.decrypt(detailAddressEnc)),
        customerPhone,
        storeUrl,
        createdAt,
        updatedAt);
  }
}
