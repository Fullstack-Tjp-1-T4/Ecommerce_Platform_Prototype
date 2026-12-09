package com.shop.domain.payment.service;

import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 결제 승인·환불용 트랜잭션 도우미.
 *
 * 결제 승인·환불이 실패하면 주문 변경은 롤백하되, 실패 기록(payment_log)·주문 FAILED 처리·토스 보상 취소는 남겨야 한다.
 * 이 "실패 후처리"는 본 작업 트랜잭션이 완전히 끝난 뒤(행 잠금 해제·DB 연결 반납 후)에 새 트랜잭션으로 한다.
 * <ul>
 *   <li>트랜잭션 안에서(또는 롤백 직후 콜백에서) 새 트랜잭션을 열면 요청 하나가 DB 연결을 2개 잡는다.
 *       한정 수량이 마감되는 순간처럼 실패가 한꺼번에 몰리면 연결 풀(기본 10개)이 바닥나 서로 기다리며 멈출 수 있다.</li>
 *   <li>MySQL에서는 잠근 주문 행을 FK로 참조하는 payment_log INSERT가 그 잠금을 기다리며 멈춘다.</li>
 * </ul>
 * 그래서 서비스는 inTransaction으로 본 작업을 하고, 예외를 잡아 inNewTransactionSafely로 후처리한 뒤 다시 던진다.
 * inTransaction은 트랜잭션 밖(컨트롤러·스케줄러에서 부르는 서비스 메서드)에서만 쓴다.
 */
@Slf4j
@Component
public class TransactionRunner {

    private final TransactionTemplate readCommitted;
    private final TransactionTemplate requiresNew;

    public TransactionRunner(PlatformTransactionManager transactionManager) {
        this.readCommitted = new TransactionTemplate(transactionManager);
        this.readCommitted.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 새 트랜잭션(READ_COMMITTED)으로 실행한다. 돌아오면(정상·예외 모두) 커밋·롤백과 DB 연결 반납까지 끝나 있다.
     * READ_COMMITTED인 이유: 공동구매 행 잠금을 기다린 뒤, 그사이 다른 트랜잭션이 커밋한 참여 기록을 읽어야
     * 같은 회원의 참여 인원을 한 번만 셀 수 있다. (MySQL 기본값 REPEATABLE_READ는 처음 읽은 시점 기준으로 읽음)
     */
    public <T> T inTransaction(Supplier<T> action) {
        return readCommitted.execute(status -> action.get());
    }

    /**
     * 새 트랜잭션으로 실행하고 바로 커밋한다. (실패 후처리용)
     * 실패하면 로그만 남기고 null을 돌려준다. 원래 에러 응답을 가리지 않기 위해서다.
     */
    public <T> T inNewTransactionSafely(String description, Supplier<T> action) {
        try {
            return requiresNew.execute(status -> action.get());
        } catch (RuntimeException e) {
            log.error("[실패 후처리 오류] {}", description, e);
            return null;
        }
    }
}
