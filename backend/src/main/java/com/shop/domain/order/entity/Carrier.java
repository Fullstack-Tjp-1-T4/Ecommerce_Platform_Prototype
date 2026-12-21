package com.shop.domain.order.entity;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 국내 택배사와 조회 페이지 주소 (운송장 조회 링크).
 * 택배사 홈페이지 주소 형식은 바뀔 수 있으므로 여기 한 곳에만 둔다. 주소가 바뀌면 이 파일의 템플릿만 고치면 되고,
 * 링크는 응답을 만들 때 계산하므로 DB는 고칠 필요가 없다.
 * 템플릿의 {n} 자리에 운송장 번호(숫자만)가 들어간다. 조회 주소를 확인하지 못한 택배사는 템플릿을 null로 두며,
 * 그러면 링크 없이 택배사 이름과 번호만 보여 준다.
 * 2026-12-21 브라우저 확인: CU 편의점택배만 조회 화면이 흰 화면에서 멈춰 null, 나머지는 정상.
 * (우체국은 13자리, 로젠은 11자리 번호여야 조회 화면에 번호가 들어간다. 택배사별 자릿수 검증은 아직 하지 않는다)
 * DB에는 enum 이름(예: CJ_LOGISTICS)으로 저장되므로 이름을 바꾸지 말 것.
 */
public enum Carrier {

    CJ_LOGISTICS("CJ대한통운", "https://trace.cjlogistics.com/next/tracking.html?wblNo={n}"),
    EPOST("우체국택배", "https://service.epost.go.kr/trace.RetrieveDomRigiTraceList.comm?sid1={n}"),
    HANJIN("한진택배", "https://www.hanjin.com/kor/CMS/DeliveryMgr/WaybillResult.do?mCode=MN038&schLang=KR&wblnumText2={n}"),
    LOTTE("롯데택배", "https://www.lotteglogis.com/home/reservation/tracking/linkView?InvNo={n}"),
    LOGEN("로젠택배", "https://www.ilogen.com/web/personal/trace/{n}"),
    KDEXP("경동택배", "https://kdexp.com/service/delivery/etc/delivery.do?barcode={n}"),
    /** 조회 화면이 흰 화면에서 멈춰 링크를 두지 않는다 (번호만 보여 줌) */
    CU_POST("CU 편의점택배", null),
    GS_POSTBOX("GS25 편의점택배", "https://www.cvsnet.co.kr/invoice/tracking.do?invoice_no={n}");

    private static final String NUMBER_PLACEHOLDER = "{n}";

    private final String displayName;
    /** 조회 페이지 주소 템플릿 ({n} = 운송장 번호). 확인하지 못한 택배사는 null */
    private final String trackingUrlTemplate;

    Carrier(String displayName, String trackingUrlTemplate) {
        this.displayName = displayName;
        this.trackingUrlTemplate = trackingUrlTemplate;
    }

    /** 화면에 보여 줄 이름 (예: CJ대한통운) */
    public String getDisplayName() {
        return displayName;
    }

    /** 이 운송장 번호의 조회 페이지 주소. 번호가 없거나 조회 주소를 모르는 택배사면 null */
    public String trackingUrl(String trackingNumber) {
        if (trackingUrlTemplate == null || trackingNumber == null || trackingNumber.isBlank()) {
            return null;
        }
        return trackingUrlTemplate.replace(NUMBER_PLACEHOLDER,
                URLEncoder.encode(trackingNumber, StandardCharsets.UTF_8));
    }
}
