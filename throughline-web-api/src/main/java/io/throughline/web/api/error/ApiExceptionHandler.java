package io.throughline.web.api.error;

import io.throughline.application.security.PermissionDeniedException;
import io.throughline.web.api.security.UnauthorizedException;
import io.throughline.workflow.GuardViolationException;
import io.throughline.workflow.IllegalTransitionException;
import io.throughline.workflow.UnauthorizedTransitionException;
import io.throughline.workflow.VersionConflictException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 统一错误映射：命令被拒绝不是技术失败，状态不变（技术方案 §6.1、§14.1）。
 *
 * <ul>
 *   <li>401：缺少或非法的调用身份。</li>
 *   <li>403：权限不足，或角色不允许该迁移。</li>
 *   <li>404：工作流或资源不存在。</li>
 *   <li>409：版本冲突、非法迁移、门禁不通过、前置状态不满足。</li>
 *   <li>400：请求内容非法。</li>
 * </ul>
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ApiError> unauthorized(UnauthorizedException e, HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", e.getMessage(), request);
    }

    @ExceptionHandler(PermissionDeniedException.class)
    public ResponseEntity<ApiError> permissionDenied(PermissionDeniedException e, HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, "PERMISSION_DENIED", e.getMessage(), request);
    }

    @ExceptionHandler(UnauthorizedTransitionException.class)
    public ResponseEntity<ApiError> transitionForbidden(UnauthorizedTransitionException e, HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, "TRANSITION_FORBIDDEN", e.getMessage(), request);
    }

    @ExceptionHandler(VersionConflictException.class)
    public ResponseEntity<ApiError> versionConflict(VersionConflictException e, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "VERSION_CONFLICT", e.getMessage(), request);
    }

    @ExceptionHandler(IllegalTransitionException.class)
    public ResponseEntity<ApiError> illegalTransition(IllegalTransitionException e, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "ILLEGAL_TRANSITION", e.getMessage(), request);
    }

    @ExceptionHandler(GuardViolationException.class)
    public ResponseEntity<ApiError> guardViolated(GuardViolationException e, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "GUARD_VIOLATED", e.getMessage(), request);
    }

    @ExceptionHandler(WorkflowNotFoundException.class)
    public ResponseEntity<ApiError> notFound(WorkflowNotFoundException e, HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", e.getMessage(), request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> resourceNotFound(ResourceNotFoundException e, HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", e.getMessage(), request);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiError> preconditionFailed(IllegalStateException e, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "PRECONDITION_FAILED", e.getMessage(), request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> invalidRequest(IllegalArgumentException e, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", e.getMessage(), request);
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String code, String message, HttpServletRequest request) {
        return ResponseEntity.status(status).body(ApiError.of(code, message, request.getRequestURI()));
    }
}
