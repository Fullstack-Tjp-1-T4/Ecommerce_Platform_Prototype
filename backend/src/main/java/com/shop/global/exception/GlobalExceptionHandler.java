package com.shop.global.exception;

import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.global.response.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** 컨트롤러에서 발생한 예외를 공통 응답(ApiResponse)으로 바꾼다. */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 비즈니스 예외 */
    @ExceptionHandler(CustomException.class)
    public ResponseEntity<ApiResponse<Void>> handleCustomException(CustomException e) {
        ErrorCode errorCode = e.getErrorCode();
        log.warn("[CustomException] {} - {}", errorCode.getCode(), e.getMessage());
        return ResponseEntity.status(errorCode.getStatus())
                .body(ApiResponse.fail(errorCode, e.getMessage()));
    }

    /** 여러 입력값 오류를 이어 붙이는 구분자. 메시지가 마침표로 끝나도 "…다., …"처럼 겹치지 않게 " / "를 쓴다 */
    static final String FIELD_ERROR_DELIMITER = " / ";

    /**
     * @Valid 검증 실패 → "필드명: 이유". 여러 개면 필드 이름순으로 " / "로 이어 붙인다.
     * 예: "email: 이메일 형식이 올바르지 않습니다. / password: 비밀번호는 …"
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::format)
                .sorted() // 검증 순서는 실행마다 다를 수 있어 필드 이름순으로 고정
                .distinct()
                .collect(Collectors.joining(FIELD_ERROR_DELIMITER));
        return invalidInput(message);
    }

    /** @RequestParam, @PathVariable 등에 붙인 검증 실패 */
    @ExceptionHandler({HandlerMethodValidationException.class, ConstraintViolationException.class})
    public ResponseEntity<ApiResponse<Void>> handleParameterValidation(Exception e) {
        return invalidInput(e.getMessage());
    }

    /** 잘못된 JSON, 타입 불일치, 필수 파라미터·헤더 누락, 지원하지 않는 Content-Type */
    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class,
            MissingRequestHeaderException.class,
            HttpMediaTypeNotSupportedException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(Exception e) {
        // Java 17이라 switch 패턴 매칭 대신 instanceof 사용
        String message;
        if (e instanceof MethodArgumentTypeMismatchException ex) {
            message = ex.getName() + ": 타입이 올바르지 않습니다.";
        } else if (e instanceof MissingServletRequestParameterException ex) {
            message = ex.getParameterName() + ": 필수 파라미터입니다.";
        } else if (e instanceof MissingRequestHeaderException ex) {
            message = ex.getHeaderName() + ": 필수 헤더입니다.";
        } else if (e instanceof HttpMediaTypeNotSupportedException ex) {
            message = "지원하지 않는 Content-Type입니다: " + ex.getContentType();
        } else {
            message = "요청 본문(JSON) 형식이 올바르지 않습니다.";
        }
        return invalidInput(message);
    }

    /** 업로드 크기 제한 초과 메시지 (application.yml spring.servlet.multipart 제한과 맞춘다. 파일·요청 크기 초과 모두 같은 메시지) */
    static final String UPLOAD_SIZE_EXCEEDED_MESSAGE = "이미지는 장당 5MB, 한 번에 10장까지 올릴 수 있어요.";

    /**
     * 업로드 파일이 spring.servlet.multipart 제한(파일 5MB, 요청 55MB)을 넘음 → 400 COMMON_001.
     * 컨트롤러에 오기 전에 Spring이 막는 경우라, 서비스의 크기 검사(예: PRODUCT_003)보다 먼저 걸린다.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleMaxUploadSize(MaxUploadSizeExceededException e) {
        return invalidInput(UPLOAD_SIZE_EXCEEDED_MESSAGE);
    }

    /** 없는 URL → 404 */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoResourceFoundException e) {
        return fail(CommonErrorCode.NOT_FOUND);
    }

    /** URL은 있지만 HTTP 메서드가 다름 → 405 */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotAllowed(HttpRequestMethodNotSupportedException e) {
        return fail(CommonErrorCode.METHOD_NOT_ALLOWED);
    }

    /** @PreAuthorize 등 메서드 보안에서 권한이 없을 때 → 403 */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException e) {
        return fail(MemberErrorCode.ACCESS_DENIED);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthentication(AuthenticationException e) {
        return fail(MemberErrorCode.LOGIN_REQUIRED);
    }

    /**
     * 그 외 모든 예외 → 500 (원인 파악을 위해 error 로그를 남긴다).
     * DB 제약 위반 등 예외 메시지·스택 트레이스에 섞인 입력값(이메일·휴대폰 번호·중복 값 등)은
     * logback 출력 단계(LogMasking, %maskedMsg·%maskedEx)에서 가려진다. Hibernate가 따로 남기는 SQL 오류 로그도 같다.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleException(Exception e) {
        log.error("[UnhandledException] {}", e.getMessage(), e);
        return fail(CommonErrorCode.INTERNAL_SERVER_ERROR);
    }

    private static String format(FieldError error) {
        return error.getField() + ": " + error.getDefaultMessage();
    }

    private ResponseEntity<ApiResponse<Void>> invalidInput(String message) {
        log.warn("[InvalidInput] {}", message);
        return ResponseEntity.status(CommonErrorCode.INVALID_INPUT.getStatus())
                .body(ApiResponse.fail(CommonErrorCode.INVALID_INPUT, message));
    }

    private ResponseEntity<ApiResponse<Void>> fail(ErrorCode errorCode) {
        return ResponseEntity.status(errorCode.getStatus()).body(ApiResponse.fail(errorCode));
    }
}
