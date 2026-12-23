package com.shop.global.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Swagger 문서(/v3/api-docs)가 토큰 없이 열리고, 회원 API 설명이 들어 있는지 확인 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SwaggerDocsTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    @DisplayName("공개 API는 자물쇠(security) 없음, 로그인 API는 전역 bearerAuth, 에러 코드 설명 포함")
    void apiDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode docs = objectMapper.readTree(body);
        JsonNode paths = docs.get("paths");

        assertThat(docs.at("/components/securitySchemes/bearerAuth/scheme").asText()).isEqualTo("bearer");

        // 공개 API: 빈 security 배열 → Swagger UI에 자물쇠가 안 보임
        for (String path : new String[] {"/api/auth/signup", "/api/auth/login", "/api/auth/reissue"}) {
            JsonNode security = paths.get(path).get("post").get("security");
            assertThat(security).as(path).isNotNull();
            assertThat(security.isEmpty()).as(path).isTrue();
        }
        // 로그인 필요한 API: 전역 security 사용 (operation에 security 없음)
        assertThat(paths.get("/api/members/me").get("get").has("security")).isFalse();

        // 성공 응답 스키마와 에러 코드 설명이 함께 있다
        JsonNode signup = paths.get("/api/auth/signup").get("post").get("responses");
        assertThat(signup.get("201").has("content")).isTrue();
        assertThat(signup.get("409").get("description").asText()).contains("MEMBER_001", "MEMBER_003");

        JsonNode password = paths.get("/api/members/me/password").get("patch").get("responses");
        assertThat(password.get("400").get("description").asText()).contains("MEMBER_004");
        JsonNode withdraw = paths.get("/api/members/me").get("delete");
        assertThat(withdraw.get("responses").get("400").get("description").asText())
                .contains("MEMBER_004", "MEMBER_005");
        assertThat(withdraw.get("description").asText()).contains("axios.delete(url, { data: { password } })");
        assertThat(paths.get("/api/admin/members").get("get").get("responses").get("403")
                .get("description").asText()).contains("AUTH_004");
    }

    @Test
    @DisplayName("Authorize는 HTTP bearer 방식: 토큰만 넣으면 Swagger UI가 'Bearer '를 붙인다 (README·프론트 안내와 일치)")
    void bearerSchemeAddsPrefix() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode scheme = objectMapper.readTree(body).at("/components/securitySchemes/bearerAuth");

        assertThat(scheme.get("type").asText()).isEqualTo("http");
        assertThat(scheme.get("scheme").asText()).isEqualTo("bearer");
        assertThat(scheme.get("bearerFormat").asText()).isEqualTo("JWT");
    }

    @Test
    @DisplayName("Authorize에 'Bearer 토큰'까지 넣으면 헤더가 'Bearer Bearer …'가 되어 401 AUTH_003")
    void doubleBearerPrefixIsRejected() throws Exception {
        mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, "Bearer Bearer abc.def.ghi"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));
    }

    @Test
    @DisplayName("공개 조회 API(카테고리·상품·공동구매·상품 리뷰 목록)는 자물쇠 없음, 같은 경로의 로그인 API는 자물쇠 유지")
    void publicGetApisHaveNoLock() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode paths = objectMapper.readTree(body).get("paths");

        for (String path : new String[] {"/api/categories", "/api/products", "/api/products/{productId}",
                "/api/products/{productId}/reviews", "/api/group-buys", "/api/group-buys/{groupBuyId}"}) {
            JsonNode security = paths.get(path).get("get").get("security");
            assertThat(security).as("GET " + path).isNotNull();
            assertThat(security.isEmpty()).as("GET " + path).isTrue();
        }
        // 로그인·관리자 API는 전역 자물쇠 그대로 (operation에 security 없음)
        for (String[] api : new String[][] {{"/api/cart-items", "get"}, {"/api/orders/me", "get"},
                {"/api/admin/members", "get"}, {"/api/admin/group-buys", "post"}, {"/api/reviews", "post"}}) {
            assertThat(paths.get(api[0]).get(api[1]).has("security")).as(api[1] + " " + api[0]).isFalse();
        }
    }

    @Test
    @DisplayName("자물쇠가 없는 GET API는 모두 토큰 없이 호출된다 (문서와 SecurityConfig가 같은 기준)")
    void unlockedGetApisArePublic() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode paths = objectMapper.readTree(body).get("paths");

        paths.fields().forEachRemaining(path -> {
            JsonNode getOperation = path.getValue().get("get");
            if (getOperation == null || !getOperation.has("security") || !getOperation.get("security").isEmpty()) {
                return;
            }
            String url = path.getKey().replaceAll("\\{[^}]+}", "999999"); // 없는 ID: 404여도 401이 아니면 공개
            try {
                int status = mockMvc.perform(get(url)).andReturn().getResponse().getStatus();
                assertThat(status).as("GET " + path.getKey()).isNotEqualTo(401);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    @DisplayName("모든 API가 태그(컨트롤러 묶음)에 들어 있다")
    void everyOperationHasTag() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode paths = objectMapper.readTree(body).get("paths");

        paths.fields().forEachRemaining(path -> path.getValue().fields().forEachRemaining(operation ->
                assertThat(operation.getValue().get("tags"))
                        .as(operation.getKey().toUpperCase() + " " + path.getKey())
                        .isNotNull()
                        .isNotEmpty()));
    }

    @Test
    @DisplayName("서버 주소는 상대 경로 \"/\" 하나 (운영 https 페이지에서 http://로 보내 막히지 않게)")
    void serverUrlIsRelative() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode servers = objectMapper.readTree(body).get("servers");

        assertThat(servers).hasSize(1);
        assertThat(servers.get(0).get("url").asText()).isEqualTo("/");
    }

    @Test
    @DisplayName("상품 이미지 삭제 API: DELETE, 관리자 자물쇠, 404에 PRODUCT_001·PRODUCT_004 설명")
    void deleteImageDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode operation = objectMapper.readTree(body)
                .at("/paths/~1api~1admin~1products~1{productId}~1images~1{imageId}/delete");

        assertThat(operation.isMissingNode()).isFalse();
        assertThat(operation.has("security")).as("전역 bearerAuth(자물쇠) 유지").isFalse();
        assertThat(operation.at("/responses/404/description").asText()).contains("PRODUCT_001", "PRODUCT_004");
        assertThat(operation.at("/responses/403/description").asText()).contains("AUTH_004");
    }

    @Test
    @DisplayName("상품 이미지 순서 변경 API: PUT /images/order, 관리자 자물쇠, 400·404·409에 PRODUCT_005·001·004·006 설명")
    void reorderImagesDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode operation = objectMapper.readTree(body)
                .at("/paths/~1api~1admin~1products~1{productId}~1images~1order/put");

        assertThat(operation.isMissingNode()).isFalse();
        assertThat(operation.has("security")).as("전역 bearerAuth(자물쇠) 유지").isFalse();
        assertThat(operation.at("/responses/400/description").asText()).contains("COMMON_001", "PRODUCT_005");
        assertThat(operation.at("/responses/403/description").asText()).contains("AUTH_004");
        assertThat(operation.at("/responses/404/description").asText()).contains("PRODUCT_001", "PRODUCT_004");
        assertThat(operation.at("/responses/409/description").asText()).contains("PRODUCT_006");
        assertThat(body).contains("ProductImageReorderRequest");
    }

    @Test
    @DisplayName("주문 상품 응답(OrderItemResponse)에 운송장 필드 carrier·carrierName·trackingNumber·trackingUrl, carrier는 택배사 enum")
    void orderItemTrackingFieldsDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode properties = objectMapper.readTree(body).at("/components/schemas/OrderItemResponse/properties");

        assertThat(properties.isMissingNode()).isFalse();
        for (String field : List.of("carrier", "carrierName", "trackingNumber", "trackingUrl")) {
            assertThat(properties.has(field)).as(field).isTrue();
        }
        List<String> carriers = new ArrayList<>();
        properties.at("/carrier/enum").forEach(value -> carriers.add(value.asText()));
        assertThat(carriers).contains("CJ_LOGISTICS", "EPOST", "HANJIN", "LOTTE", "LOGEN");
    }

    @Test
    @DisplayName("운송장 관리자 API: 목록 GET·일괄 등록 PUT·삭제 DELETE, 관리자 자물쇠, ORDER_011·ORDER_012·GROUP_BUY_001 설명")
    void trackingDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode paths = objectMapper.readTree(body).get("paths");
        JsonNode list = paths.at("/~1api~1admin~1group-buys~1{groupBuyId}~1shipments/get");
        JsonNode register = paths.at("/~1api~1admin~1group-buys~1{groupBuyId}~1trackings/put");
        JsonNode delete = paths.at("/~1api~1admin~1group-buys~1{groupBuyId}~1order-items~1{orderItemId}~1tracking/delete");

        for (JsonNode operation : List.of(list, register, delete)) {
            assertThat(operation.isMissingNode()).isFalse();
            assertThat(operation.has("security")).as("전역 bearerAuth(자물쇠) 유지").isFalse();
            assertThat(operation.get("tags").get(0).asText()).isEqualTo("Admin - Shipping");
            assertThat(operation.at("/responses/403/description").asText()).contains("AUTH_004");
            assertThat(operation.at("/responses/404/description").asText()).contains("GROUP_BUY_001");
        }
        assertThat(list.get("parameters").findValuesAsText("name")).contains("page", "size");
        assertThat(register.at("/responses/400/description").asText()).contains("COMMON_001");
        assertThat(register.at("/responses/404/description").asText()).contains("ORDER_012");
        assertThat(register.at("/responses/409/description").asText()).contains("ORDER_011");
        assertThat(register.get("description").asText()).contains("배송 단계는 바꾸지 않습니다");
        assertThat(delete.at("/responses/404/description").asText()).contains("ORDER_012");
        assertThat(delete.at("/responses/409/description").asText()).contains("ORDER_011");
        assertThat(body).contains("TrackingRegisterRequest", "ShipmentListResponse");
    }

    @Test
    @DisplayName("12. 내 리뷰 목록 API: GET /api/reviews/me, 로그인 자물쇠, page·size만 받고 sort 없음, 401·403 설명")
    void myReviewsDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode operation = objectMapper.readTree(body).at("/paths/~1api~1reviews~1me/get");

        assertThat(operation.isMissingNode()).isFalse();
        assertThat(operation.has("security")).as("전역 bearerAuth(자물쇠) 유지").isFalse();
        assertThat(operation.get("tags").get(0).asText()).isEqualTo("Review");
        assertThat(operation.get("parameters").findValuesAsText("name")).containsExactlyInAnyOrder("page", "size");
        assertThat(operation.get("description").asText()).contains("최신순", "최대 100", "orderItemId");
        assertThat(operation.at("/responses/401/description").asText()).contains("AUTH_002", "AUTH_003", "AUTH_005");
        assertThat(operation.at("/responses/403/description").asText()).contains("AUTH_004");
        assertThat(body).contains("MyReviewResponse");
    }

    @Test
    @DisplayName("내 주문 목록: status(선택, 여러 개, 주문 상태 enum) 파라미터와 size 최대 100·400 COMMON_001 설명")
    void myOrdersStatusAndSizeDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode operation = objectMapper.readTree(body).at("/paths/~1api~1orders~1me/get");

        JsonNode statusParam = null;
        for (JsonNode parameter : operation.get("parameters")) {
            if ("status".equals(parameter.get("name").asText())) {
                statusParam = parameter;
            }
        }
        assertThat(statusParam).as("status 파라미터").isNotNull();
        assertThat(statusParam.get("in").asText()).isEqualTo("query");
        assertThat(statusParam.path("required").asBoolean(false)).isFalse();
        assertThat(statusParam.at("/schema/type").asText()).isEqualTo("array");
        List<String> values = new ArrayList<>();
        statusParam.at("/schema/items/enum").forEach(value -> values.add(value.asText()));
        assertThat(values).containsExactly("PENDING", "PAID", "CONFIRMED", "CANCELED", "FAILED");
        assertThat(statusParam.get("description").asText()).contains("여러 개", "안 넣으면 전체");
        assertThat(operation.get("parameters").findValuesAsText("name")).contains("page", "size", "sort");
        assertThat(operation.get("description").asText())
                .contains("최대 100", "status=PAID&status=CONFIRMED", "totalElements", "400 COMMON_001");
        assertThat(operation.at("/responses/400/description").asText()).contains("COMMON_001");
    }

    @Test
    @DisplayName("주문 응답 보강: 내 주문 목록에 items, 주문 상품에 모집 현황·혼자 배송비·절감액(모집 중이면 예상값) 설명")
    void orderItemFieldsDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode docs = objectMapper.readTree(body);
        JsonNode item = docs.at("/components/schemas/OrderItemResponse/properties");

        for (String field : new String[] {"participantCount", "targetCount", "endAt", "soloShippingFee", "savingAmount"}) {
            assertThat(item.has(field)).as(field).isTrue();
        }
        assertThat(item.at("/savingAmount/description").asText()).contains("예상값", "확정 배송비", "null");
        assertThat(item.at("/soloShippingFee/description").asText()).contains("혼자 살 때 배송비");
        assertThat(docs.at("/components/schemas/OrderSummaryResponse/properties/items").isMissingNode()).isFalse();
        assertThat(docs.at("/paths/~1api~1orders~1me/get/description").asText()).contains("items", "예상값");
    }

    @Test
    @DisplayName("리뷰 절감 인증: ReviewResponse·MyReviewResponse에 savingAmount 설명 (확정 배송비 기준, 예상값, null 조건)")
    void reviewSavingAmountDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode schemas = objectMapper.readTree(body).at("/components/schemas");

        for (String schema : new String[] {"ReviewResponse", "MyReviewResponse"}) {
            assertThat(schemas.at("/" + schema + "/properties/savingAmount/description").asText())
                    .as(schema).contains("확정 배송비", "예상값", "null");
        }
    }

    @Test
    @DisplayName("20-1. 리뷰 사진 API: 업로드(multipart files)·삭제, 로그인 자물쇠, 5장·형식·REVIEW_004/005 설명")
    void reviewImageApiDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode paths = objectMapper.readTree(body).at("/paths");

        JsonNode upload = paths.at("/~1api~1reviews~1{reviewId}~1images/post");
        assertThat(upload.isMissingNode()).isFalse();
        assertThat(upload.has("security")).as("전역 bearerAuth(자물쇠) 유지").isFalse();
        assertThat(upload.get("tags").get(0).asText()).isEqualTo("Review");
        assertThat(upload.at("/requestBody/content/multipart~1form-data/schema/properties/files").isMissingNode())
                .isFalse();
        assertThat(upload.get("description").asText()).contains("5장", "jpg", "5MB", "POST /api/reviews");
        assertThat(upload.at("/responses/400/description").asText()).contains("PRODUCT_002", "PRODUCT_003", "COMMON_001");
        assertThat(upload.at("/responses/403/description").asText()).contains("REVIEW_004");
        assertThat(upload.at("/responses/404/description").asText()).contains("REVIEW_001");

        JsonNode delete = paths.at("/~1api~1reviews~1{reviewId}~1images~1{imageId}/delete");
        assertThat(delete.isMissingNode()).isFalse();
        assertThat(delete.has("security")).isFalse();
        assertThat(delete.at("/responses/403/description").asText()).contains("REVIEW_004");
        assertThat(delete.at("/responses/404/description").asText()).contains("REVIEW_001", "REVIEW_005");
    }

    @Test
    @DisplayName("20-2. 리뷰 사진 필드: ReviewResponse·MyReviewResponse에 imageUrls·images 설명, ReviewImageResponse에 imageId·imageUrl·sortOrder")
    void reviewImageFieldDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode schemas = objectMapper.readTree(body).at("/components/schemas");

        for (String schema : new String[] {"ReviewResponse", "MyReviewResponse"}) {
            assertThat(schemas.at("/" + schema + "/properties/imageUrls/description").asText())
                    .as(schema).contains("빈 배열", "/uploads");
            assertThat(schemas.at("/" + schema + "/properties/images/description").asText())
                    .as(schema).contains("imageId");
        }
        JsonNode image = schemas.at("/ReviewImageResponse/properties");
        for (String field : new String[] {"imageId", "imageUrl", "sortOrder"}) {
            assertThat(image.has(field)).as(field).isTrue();
        }
    }

    @Test
    @DisplayName("원산지 목록 API: GET /api/products/origin-countries 자물쇠 없음(공개), Product 태그, 기준·합치기·정렬 설명, 응답 name·productCount")
    void originCountryDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode docs = objectMapper.readTree(body);

        JsonNode list = docs.at("/paths/~1api~1products~1origin-countries/get");
        assertThat(list.isMissingNode()).isFalse();
        assertThat(list.get("security")).as("공개 API: 빈 security 배열").isNotNull();
        assertThat(list.get("security").isEmpty()).isTrue();
        assertThat(list.get("tags").get(0).asText()).isEqualTo("Product");
        assertThat(list.get("description").asText())
                .contains("가장 최근 공동구매", "?country=", "totalElements", "대소문자", "가운데 띄어쓰기", "가나다순");
        assertThat(list.at("/responses/200").toString()).as("200 응답이 원산지 목록 스키마를 가리킴")
                .contains("OriginCountryResponse");

        JsonNode fields = docs.at("/components/schemas/OriginCountryResponse/properties");
        assertThat(fields.at("/name/description").asText()).contains("?country=");
        assertThat(fields.at("/productCount/description").asText()).contains("totalElements");

        JsonNode country = null;
        for (JsonNode parameter : docs.at("/paths/~1api~1products/get/parameters")) {
            if (parameter.get("name").asText().equals("country")) {
                country = parameter;
            }
        }
        assertThat(country).isNotNull();
        assertThat(country.get("description").asText()).contains("앞뒤 공백", "대소문자", "부분 일치 안 함");
    }

    @Test
    @DisplayName("배송지 필터: GET /api/products shippingRegion(DOMESTIC·REMOTE) 파라미터와 설명, 등록 요청·응답의 remoteAreaShippable")
    void shippingRegionDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode docs = objectMapper.readTree(body);

        JsonNode list = docs.at("/paths/~1api~1products/get");
        assertThat(list.get("description").asText()).contains("?shippingRegion=REMOTE");
        JsonNode region = null;
        for (JsonNode parameter : list.get("parameters")) {
            if (parameter.get("name").asText().equals("shippingRegion")) {
                region = parameter;
            }
        }
        assertThat(region).isNotNull();
        assertThat(region.get("required").asBoolean()).isFalse();
        assertThat(region.get("description").asText()).contains("DOMESTIC", "REMOTE", "제주·도서산간", "COMMON_001");
        List<String> values = new ArrayList<>();
        region.at("/schema/enum").forEach(v -> values.add(v.asText()));
        assertThat(values).containsExactly("DOMESTIC", "REMOTE");

        JsonNode request = docs.at("/components/schemas/GroupBuyCreateRequest");
        assertThat(request.at("/properties/remoteAreaShippable/description").asText()).contains("빼면 true");
        assertThat(request.at("/properties/remoteAreaShippable/type").asText()).isEqualTo("boolean");
        assertThat(request.get("required").toString()).doesNotContain("remoteAreaShippable");

        for (String schema : new String[]{"GroupBuyListResponse", "GroupBuyDetailResponse", "ProductGroupBuySummary"}) {
            assertThat(docs.at("/components/schemas/" + schema + "/properties/remoteAreaShippable/type").asText())
                    .as(schema).isEqualTo("boolean");
        }
    }
}
