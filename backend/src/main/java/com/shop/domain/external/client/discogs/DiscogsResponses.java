package com.shop.domain.external.client.discogs;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.List;

/** Discogs API 응답 중 쓰는 필드만 (나머지는 무시) */
final class DiscogsResponses {

    private DiscogsResponses() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchResponse(Pagination pagination, List<SearchItem> results) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Pagination(int page, int pages, @JsonProperty("per_page") int perPage, int items) {
    }

    /** GET /database/search 결과 한 건. title은 "아티스트 - 앨범" */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchItem(Long id, String title, String country,
                      @JsonProperty("cover_image") String coverImage,
                      List<String> format,
                      List<Format> formats) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Format(String name, String qty, String text, List<String> descriptions) {
    }

    /** GET /releases/{id}. title은 앨범명만, 아티스트는 artists[] */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Release(Long id, String title, List<Artist> artists, String country, Integer year,
                   List<Format> formats, List<Image> images, List<Label> labels,
                   @JsonProperty("lowest_price") BigDecimal lowestPrice,
                   @JsonProperty("num_for_sale") Integer numForSale,
                   @JsonProperty("estimated_weight") Integer estimatedWeight,
                   String uri) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Artist(String name, String join) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Image(String type, String uri) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Label(String name) {
    }
}
