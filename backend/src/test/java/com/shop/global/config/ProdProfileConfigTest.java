package com.shop.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

/** application-prod.yml에 실제 값이 들어가지 않았는지 확인 */
class ProdProfileConfigTest {

    @Test
    @DisplayName("모든 값이 ${...} 자리표시자, Swagger는 SWAGGER_ENABLED(기본 false), 비밀 값은 기본값 없음")
    void onlyPlaceholders() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-prod.yml"));
        Properties props = yaml.getObject();

        assertThat(props).isNotEmpty();
        props.forEach((key, value) ->
                assertThat(value.toString()).as(key.toString()).matches("^\\$\\{[A-Z_]+(:[^}]*)?}$"));

        assertThat(props.getProperty("springdoc.api-docs.enabled")).isEqualTo("${SWAGGER_ENABLED:false}");
        assertThat(props.getProperty("springdoc.swagger-ui.enabled")).isEqualTo("${SWAGGER_ENABLED:false}");
        assertThat(props.getProperty("app.jwt.secret")).isEqualTo("${JWT_SECRET}");
        assertThat(props.getProperty("spring.datasource.password")).isEqualTo("${DB_PASSWORD}");
    }
}
