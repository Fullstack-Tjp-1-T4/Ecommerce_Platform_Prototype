package com.shop.global.customs;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.stereotype.Component;

/**
 * 엔티티의 개인통관고유부호를 DB에 암호문("v1:...")으로 저장하고, 읽을 때 원문으로 되돌린다.
 * 쓰는 쪽에서 @Convert(converter = CustomsCodeConverter.class)로 붙인다.
 * Spring Boot가 Hibernate에 Spring 빈 컨테이너를 연결해 두어서 생성자 주입이 된다.
 */
@Component
@Converter
public class CustomsCodeConverter implements AttributeConverter<String, String> {

    private final CustomsCodeCipher cipher;

    public CustomsCodeConverter(CustomsCodeCipher cipher) {
        this.cipher = cipher;
    }

    @Override
    public String convertToDatabaseColumn(String attribute) {
        return cipher.encrypt(attribute);
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        return cipher.decrypt(dbData);
    }
}
