package com.shop.domain.cart.repository;

import com.shop.domain.cart.entity.CartItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    Optional<CartItem> findByMemberIdAndGroupBuyId(Long memberId, Long groupBuyId);

    /** 내 장바구니 (공동구매·상품을 함께 가져와 N+1을 막는다. 최근에 담은 순) */
    @Query("select c from CartItem c join fetch c.groupBuy g join fetch g.product"
            + " where c.member.id = :memberId order by c.id desc")
    List<CartItem> findAllWithGroupBuyByMemberId(@Param("memberId") Long memberId);
}
