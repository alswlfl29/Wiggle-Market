package com.ssafy.market.common.crypto;

public interface PiiCipher {

  String encrypt(String plaintext);

  String decrypt(String ciphertext);
}
