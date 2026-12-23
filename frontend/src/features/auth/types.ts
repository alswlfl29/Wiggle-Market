export type MemberRole = 'MEMBER' | 'SELLER' | 'ADMIN';

export type AuthFlow = 'MEMBER' | 'SELLER';

export type RegionLevel = 'SIGUNGU' | 'DONG';

export interface MemberProfile {
  id: string;
  role: MemberRole;
  name: string;
  email: string;
  phone: string;
  nickname: string;
  profile_image_url: string | null;
  region: string | null;
}

export interface NaverBasicProfile {
  name: string | null;
  email: string | null;
  phone: string | null;
  profile_image_url: string | null;
}

export interface AuthExchangeAuthenticatedData {
  mode: 'AUTHENTICATED';
  expires_at: string;
  member: MemberProfile;
  return_to: string;
}

export interface AuthExchangeSignupRequiredData {
  mode: 'SIGNUP_REQUIRED';
  expires_at: string;
  flow: AuthFlow;
  basic: NaverBasicProfile;
  missing_fields: string[];
  return_to: string;
}

export type AuthExchangeData = AuthExchangeAuthenticatedData | AuthExchangeSignupRequiredData;

export interface SignupContext {
  flow: AuthFlow;
  expiresAt: string;
  basic: NaverBasicProfile;
  missingFields: string[];
  returnTo: string;
}

export interface MemberSignupBasicPayload {
  name: string;
  email: string;
  phone: string;
  profile_image_url?: string | null;
}

export interface MemberSignupRequest {
  basic: MemberSignupBasicPayload;
  nickname: string;
  region_code: string;
  region_level: RegionLevel;
  terms_agreed: boolean;
  privacy_agreed: boolean;
}

export interface MemberSignupResponse {
  expires_at: string;
  member: MemberProfile;
  return_to: string;
}

export interface SellerSelfProfile {
  id: string;
  display_name: string;
  introduction: string;
  customer_phone: string;
  store_url: string | null;
  legal_name: string;
  birth_date_masked: string | null;
  postal_code: string;
  road_address: string;
  detail_address: string | null;
  created_at: string;
  updated_at: string;
}

export interface SellerSignupProfilePayload {
  legal_name: string;
  birth_date: string | null;
  display_name: string;
  store_url: string | null;
  introduction: string;
  customer_phone: string;
  postal_code: string;
  road_address: string;
  detail_address: string | null;
  region_code: string;
  region_level: RegionLevel;
}

export interface SellerSignupRequest {
  basic: MemberSignupBasicPayload;
  seller: SellerSignupProfilePayload;
  terms_agreed: boolean;
  privacy_agreed: boolean;
}

export interface SellerSignupResponse {
  expires_at: string;
  member: MemberProfile;
  seller: SellerSelfProfile;
  return_to: string;
}

export interface SelectedRegion {
  regionCode: string;
  regionLevel: RegionLevel;
  displayName: string;
  sido?: string;
  sigungu?: string;
  dong?: string;
}

export interface SelectedAddress extends SelectedRegion {
  postalCode: string;
  roadAddress: string;
}

export interface AddressSearchResultItem {
  id: string;
  roadAddress: string;
  jibunAddress: string;
  zonecode: string;
  sido: string;
  sigungu: string;
  bname: string;
  bcode: string;
  sigunguCode: string;
}

export interface MemberProfileUpdateRequest {
  nickname?: string;
  region_code?: string;
  region_level?: RegionLevel;
}
