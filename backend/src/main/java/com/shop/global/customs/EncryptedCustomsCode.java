package com.shop.global.customs;

/**
 * 저장할 개인통관고유부호. 원문은 담지 않는다.
 *
 * @param stored 암호문 ("v2:...")
 * @param masked 응답용 마스킹 값 (예: P********9012)
 */
public record EncryptedCustomsCode(String stored, String masked) {

    @Override
    public String toString() {
        return "EncryptedCustomsCode[stored=****, masked=" + masked + "]";
    }
}
