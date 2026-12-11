package com.shop.domain.cart.service;

import com.shop.domain.cart.dto.CartItemAddRequest;
import com.shop.domain.cart.dto.CartItemResponse;
import com.shop.domain.cart.dto.CartItemUpdateRequest;
import com.shop.domain.cart.dto.CartResponse;
import com.shop.domain.cart.entity.CartItem;
import com.shop.domain.cart.exception.CartErrorCode;
import com.shop.domain.cart.repository.CartItemRepository;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.exception.GroupBuyErrorCode;
import com.shop.domain.groupbuy.service.GroupBuyService;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.service.MemberService;
import com.shop.domain.order.service.PurchaseLimitService;
import com.shop.global.exception.CustomException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 장바구니 담기·조회·수정·삭제. 장바구니에서 주문하기는 백엔드C(주문) 담당. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CartService {

    private final CartItemRepository cartItemRepository;
    private final MemberService memberService;
    private final GroupBuyService groupBuyService;
    private final PurchaseLimitService purchaseLimitService;
    private final Clock clock;

    /**
     * 장바구니 담기. 이미 담긴 공동구매면 수량을 더한다. 반환값은 cartItemId
     * 담긴 수량은 남은 수량(CART_003)과 1인당 최대 구매 수량(이미 결제한 수량 포함, GROUP_BUY_007)을 넘을 수 없다.
     */
    @Transactional
    public Long addCartItem(Long memberId, CartItemAddRequest request) {
        Member member = memberService.findMember(memberId);
        GroupBuy groupBuy = groupBuyService.findGroupBuy(request.groupBuyId());
        if (!groupBuy.isPurchasable(LocalDateTime.now(clock))) {
            throw new CustomException(GroupBuyErrorCode.NOT_PURCHASABLE);
        }

        Optional<CartItem> existing = cartItemRepository.findByMemberIdAndGroupBuyId(memberId, groupBuy.getId());
        int newQuantity = existing.map(CartItem::getQuantity).orElse(0) + request.quantity();
        validateQuantity(memberId, groupBuy, newQuantity);

        if (existing.isPresent()) {
            existing.get().addQuantity(request.quantity());
            return existing.get().getId();
        }
        return cartItemRepository.save(CartItem.create(member, groupBuy, request.quantity())).getId();
    }

    /** 내 장바구니 조회 */
    public CartResponse getCart(Long memberId) {
        LocalDateTime now = LocalDateTime.now(clock);
        return CartResponse.from(cartItemRepository.findAllWithGroupBuyByMemberId(memberId).stream()
                .map(cartItem -> CartItemResponse.of(cartItem, now,
                        purchaseLimitService.hasPaid(memberId, cartItem.getGroupBuy().getId())))
                .toList());
    }

    /** 수량 변경 (본인 항목만). 담기와 같은 수량 검사 */
    @Transactional
    public void updateCartItem(Long memberId, Long cartItemId, CartItemUpdateRequest request) {
        CartItem cartItem = findOwnedCartItem(memberId, cartItemId);
        validateQuantity(memberId, cartItem.getGroupBuy(), request.quantity());
        cartItem.changeQuantity(request.quantity());
    }

    /** 삭제 (본인 항목만) */
    @Transactional
    public void deleteCartItem(Long memberId, Long cartItemId) {
        cartItemRepository.delete(findOwnedCartItem(memberId, cartItemId));
    }

    private CartItem findOwnedCartItem(Long memberId, Long cartItemId) {
        CartItem cartItem = cartItemRepository.findById(cartItemId)
                .orElseThrow(() -> new CustomException(CartErrorCode.CART_ITEM_NOT_FOUND));
        if (!cartItem.isOwnedBy(memberId)) {
            throw new CustomException(CartErrorCode.NOT_CART_ITEM_OWNER);
        }
        return cartItem;
    }

    /** 담는 수량은 공동구매의 남은 수량(CART_003)과, 이미 결제한 수량을 더해 1인당 최대 구매 수량(GROUP_BUY_007)을 넘을 수 없다. */
    private void validateQuantity(Long memberId, GroupBuy groupBuy, int quantity) {
        if (quantity > groupBuy.getRemainingQuantity()) {
            throw new CustomException(CartErrorCode.QUANTITY_EXCEEDED);
        }
        purchaseLimitService.validate(memberId, groupBuy, quantity, null);
    }
}
