package com.shop;

import com.shop.global.config.ServerTimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ShopApplication {

    public static void main(String[] args) {
        ServerTimeZone.apply(); // 가장 먼저: 서버가 UTC여도 한국 시간(Asia/Seoul)으로 동작
        SpringApplication.run(ShopApplication.class, args);
    }
}
