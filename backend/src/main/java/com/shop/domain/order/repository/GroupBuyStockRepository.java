package com.shop.domain.order.repository;

import com.shop.domain.groupbuy.entity.GroupBuy;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 공동구매 판매 수량·참여 인원·마감·배송 단계 변경용 (백엔드C).
 * group_buy 테이블과 GroupBuyRepository는 백엔드B 담당이라 따로 둔다.
 *
 * 판매 수량은 조건부 UPDATE 한 번으로 바꾼다. (설계서 9-3, 12/03 결정)
 * UPDATE는 행을 잠그고 최신 값으로 조건을 확인하므로, 여러 명이 동시에 결제해도 한정 수량(max_count)을 넘지 않는다.
 * 바뀐 행이 0개면 조건에 맞지 않은 것(수량 부족·마감)이므로 호출한 쪽에서 예외를 던져 전체를 롤백한다.
 */
public interface GroupBuyStockRepository extends Repository<GroupBuy, Long> {

    /** 결제 승인: 판매 수량 증가. 모집 중이고 기간 안이며 남은 수량이 충분할 때만 바뀐다. 반환값은 바뀐 행 수 */
    @Modifying(flushAutomatically = true)
    @Query("update GroupBuy g set g.currentCount = g.currentCount + :quantity"
            + " where g.id = :groupBuyId"
            + " and g.status = com.shop.domain.groupbuy.entity.GroupBuyStatus.OPEN"
            + " and g.startAt <= :now and g.endAt > :now"
            + " and g.currentCount + :quantity <= g.maxCount")
    int increaseCurrentCount(@Param("groupBuyId") Long groupBuyId, @Param("quantity") int quantity,
                             @Param("now") LocalDateTime now);

    /** 참여 취소: 판매 수량 감소. 모집 중이고 마감 전일 때만 바뀐다. 반환값은 바뀐 행 수 */
    @Modifying(flushAutomatically = true)
    @Query("update GroupBuy g set g.currentCount = g.currentCount - :quantity"
            + " where g.id = :groupBuyId"
            + " and g.status = com.shop.domain.groupbuy.entity.GroupBuyStatus.OPEN"
            + " and g.endAt > :now and g.currentCount >= :quantity")
    int decreaseCurrentCount(@Param("groupBuyId") Long groupBuyId, @Param("quantity") int quantity,
                             @Param("now") LocalDateTime now);

    /** 참여 인원 +1 (이 회원이 처음 참여할 때만 부른다) */
    @Modifying(flushAutomatically = true)
    @Query("update GroupBuy g set g.participantCount = g.participantCount + 1 where g.id = :groupBuyId")
    int increaseParticipantCount(@Param("groupBuyId") Long groupBuyId);

    /** 참여 인원 -1 (이 회원의 다른 참여가 남아 있지 않을 때만 부른다) */
    @Modifying(flushAutomatically = true)
    @Query("update GroupBuy g set g.participantCount = g.participantCount - 1"
            + " where g.id = :groupBuyId and g.participantCount > 0")
    int decreaseParticipantCount(@Param("groupBuyId") Long groupBuyId);

    /** 지금 참여할 수 있는 공동구매인지 (조건부 UPDATE가 0건일 때 이유가 수량 부족인지 마감인지 가리기 위해 DB 값을 다시 읽는다) */
    @Query("select case when count(g) > 0 then true else false end from GroupBuy g"
            + " where g.id = :groupBuyId"
            + " and g.status = com.shop.domain.groupbuy.entity.GroupBuyStatus.OPEN"
            + " and g.startAt <= :now and g.endAt > :now")
    boolean isJoinable(@Param("groupBuyId") Long groupBuyId, @Param("now") LocalDateTime now);

    /** 마감 시각이 지났는데 아직 모집 중(OPEN)인 공동구매 ID (스케줄러) */
    @Query("select g.id from GroupBuy g"
            + " where g.status = com.shop.domain.groupbuy.entity.GroupBuyStatus.OPEN"
            + " and g.endAt <= :now order by g.id")
    List<Long> findExpiredOpenIds(@Param("now") LocalDateTime now);

    /** 행을 잠그고 조회 (마감 처리·배송 단계 변경) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from GroupBuy g where g.id = :groupBuyId")
    Optional<GroupBuy> findByIdForUpdate(@Param("groupBuyId") Long groupBuyId);
}
