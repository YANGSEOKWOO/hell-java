package com.example.performance_lab.exception;

import com.example.performance_lab.dto.ErrorResponse;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 1자 검색어, 잘못된 커서·id(TSID 형식 아님), 비어 있는 제목 등 입력 오류 */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleIllegalArgument(IllegalArgumentException e) {
        return new ErrorResponse("BAD_REQUEST", e.getMessage());
    }

    /** sort=BAD, scope=BAD 처럼 enum으로 바꿀 수 없는 값 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return new ErrorResponse("BAD_REQUEST", "'" + e.getName() + "' 값이 올바르지 않습니다: " + e.getValue());
    }

    /** 깨진 JSON, 빈 본문, 타입이 맞지 않는 필드("tags": "java") */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleNotReadable(HttpMessageNotReadableException e) {
        return new ErrorResponse("BAD_REQUEST", "요청 본문을 읽을 수 없습니다.");
    }

    /** @Valid 요청 본문 검증 실패: 첫 번째 위반 메시지를 준다 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleInvalidBody(MethodArgumentNotValidException e) {
        return new ErrorResponse("BAD_REQUEST", firstMessage(e.getBindingResult().getAllErrors()));
    }

    /** @Size 같은 요청 파라미터 검증 실패 */
    @ExceptionHandler(HandlerMethodValidationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleInvalidParam(HandlerMethodValidationException e) {
        return new ErrorResponse("BAD_REQUEST", firstMessage(e.getAllErrors()));
    }

    private static String firstMessage(List<? extends MessageSourceResolvable> errors) {
        return errors.stream().map(MessageSourceResolvable::getDefaultMessage).findFirst()
                .orElse("요청이 올바르지 않습니다.");
    }

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse handleNotFound(NotFoundException e) {
        return new ErrorResponse("NOT_FOUND", e.getMessage());
    }

    @ExceptionHandler(UnauthorizedException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ErrorResponse handleUnauthorized(UnauthorizedException e) {
        return new ErrorResponse("UNAUTHORIZED", e.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ErrorResponse handleForbidden(ForbiddenException e) {
        return new ErrorResponse("FORBIDDEN", e.getMessage());
    }
}
