package com.shop.domain.member.validator;

/**
 * 회원 탈퇴 전에 다른 도메인이 "지금 탈퇴해도 되는지" 검사하는 확장 지점.
 *
 * 구현체를 스프링 빈(@Component)으로 등록하면 MemberService.withdraw()가 탈퇴 처리 전에 모두 호출한다.
 * 탈퇴를 막으려면 CustomException을 던진다. (그러면 탈퇴는 아무것도 바뀌지 않고 그 에러로 응답한다)
 *
 * 지금은 구현체가 없다.
 * 예정: 백엔드C가 "진행 중인 주문이 있으면 탈퇴 불가"를 이 인터페이스로 붙인다.
 * 예) {@code @Component class OrderWithdrawalValidator implements MemberWithdrawalValidator { ... }}
 */
public interface MemberWithdrawalValidator {

    void validate(Long memberId);
}
