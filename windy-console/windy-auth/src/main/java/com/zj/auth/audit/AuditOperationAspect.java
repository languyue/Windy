package com.zj.auth.audit;

import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditIgnore;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditOutcome;
import com.zj.contract.support.exception.CommonException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.validation.BindingResult;
import org.springframework.web.multipart.MultipartFile;

/**
 * 管理操作与业务操作审计切面。
 *
 * <p>方法级 {@link AuditOperation} 精确声明一次操作；类级声明作为该控制器所有写请求的默认配置，
 * 方法级声明优先，未声明的字段回退到类级配置；标注 {@link AuditIgnore} 的方法跳过类级自动审计。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Aspect
@Component
public class AuditOperationAspect {

    private static final ParameterNameDiscoverer PARAMETER_NAME_DISCOVERER =
        new DefaultParameterNameDiscoverer();

    private static final ExpressionParser SPEL_PARSER = new SpelExpressionParser();

    private final AuditService auditService;

    public AuditOperationAspect(AuditService auditService) {
        this.auditService = auditService;
    }

    @Around("@annotation(com.zj.common.audit.AuditOperation)"
        + " || @within(com.zj.common.audit.AuditOperation)")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        Method method = resolveMethod(joinPoint);
        if (method == null || method.isAnnotationPresent(AuditIgnore.class)) {
            return joinPoint.proceed();
        }
        Class<?> targetClass = resolveTargetClass(joinPoint, method);
        AuditOperation classOperation = targetClass.getAnnotation(AuditOperation.class);
        AuditOperation methodOperation = method.getAnnotation(AuditOperation.class);
        AuditOperation auditOperation = methodOperation != null ? methodOperation : classOperation;
        if (auditOperation == null) {
            return joinPoint.proceed();
        }
        if (methodOperation == null && !isWriteRequest()) {
            return joinPoint.proceed();
        }
        String action = resolveAction(classOperation, methodOperation, method, targetClass);
        long startTime = System.currentTimeMillis();
        try {
            Object result = joinPoint.proceed();
            record(joinPoint, auditOperation, classOperation, action, AuditOutcome.SUCCESS, null,
                System.currentTimeMillis() - startTime);
            return result;
        } catch (Throwable throwable) {
            AuditOutcome outcome = throwable instanceof AccessDeniedException
                ? AuditOutcome.DENIED : AuditOutcome.FAILURE;
            record(joinPoint, auditOperation, classOperation, action, outcome, throwable,
                System.currentTimeMillis() - startTime);
            throw throwable;
        }
    }

    private Method resolveMethod(ProceedingJoinPoint joinPoint) {
        if (!(joinPoint.getSignature() instanceof MethodSignature)) {
            return null;
        }
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        Object target = joinPoint.getTarget();
        if (target == null) {
            return method;
        }
        return AopUtils.getMostSpecificMethod(method, target.getClass());
    }

    private Class<?> resolveTargetClass(ProceedingJoinPoint joinPoint, Method method) {
        Object target = joinPoint.getTarget();
        return target == null ? method.getDeclaringClass() : target.getClass();
    }

    /**
     * 类级声明只对写请求生效，避免把 GET 查询接口一并记入审计
     */
    private boolean isWriteRequest() {
        HttpServletRequest request = ClientRequestInfo.currentRequest();
        if (request == null) {
            return false;
        }
        String method = request.getMethod();
        return "POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)
            || "DELETE".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method);
    }

    /**
     * 动作名：方法级显式 action 优先，其次由类级动作前缀（或控制器名）加方法名短横线生成
     */
    private String resolveAction(AuditOperation classOperation, AuditOperation methodOperation,
        Method method, Class<?> targetClass) {
        if (methodOperation != null && StringUtils.isNotBlank(methodOperation.action())) {
            return methodOperation.action();
        }
        String prefix = classOperation != null && StringUtils.isNotBlank(classOperation.action())
            ? classOperation.action() : camelToKebab(stripRestSuffix(targetClass.getSimpleName()));
        return prefix + "." + camelToKebab(method.getName());
    }

    private String stripRestSuffix(String simpleName) {
        if (simpleName.endsWith("Rest") && simpleName.length() > 4) {
            return simpleName.substring(0, simpleName.length() - 4);
        }
        return simpleName;
    }

    private String camelToKebab(String value) {
        if (StringUtils.isBlank(value)) {
            return "unknown";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (Character.isUpperCase(current)) {
                if (builder.length() > 0 && builder.charAt(builder.length() - 1) != '-') {
                    builder.append('-');
                }
                builder.append(Character.toLowerCase(current));
            } else if (current == '_') {
                builder.append('-');
            } else {
                builder.append(current);
            }
        }
        return builder.toString();
    }

    private void record(ProceedingJoinPoint joinPoint, AuditOperation auditOperation,
        AuditOperation classOperation, String action, AuditOutcome outcome, Throwable throwable,
        long durationMs) {
        try {
            String targetType = firstNonBlank(auditOperation.targetType(),
                classOperation == null ? null : classOperation.targetType());
            String targetId = resolveValue(firstNonBlank(auditOperation.targetId(),
                classOperation == null ? null : classOperation.targetId()), joinPoint);
            String targetName = resolveValue(firstNonBlank(auditOperation.targetName(),
                classOperation == null ? null : classOperation.targetName()), joinPoint);
            AuditEvent event = new AuditEvent()
                .setCategory(auditOperation.category())
                .setAction(action)
                .setOutcome(outcome)
                .setRiskLevel(auditOperation.riskLevel())
                .setTargetType(StringUtils.isBlank(targetType) ? null : targetType)
                .setTargetId(targetId)
                .setTargetName(targetName)
                .setDurationMs(durationMs);
            if (throwable != null) {
                if (throwable instanceof CommonException) {
                    CommonException commonException = (CommonException) throwable;
                    event.setErrorCode(commonException.getCode());
                    event.setErrorMessage(commonException.getMsg());
                } else {
                    event.setErrorMessage(throwable.getMessage());
                }
            }
            if (auditOperation.recordDetail()) {
                event.setDetail(auditService.serializeDetail(buildDetail(joinPoint)));
            }
            auditService.record(event);
        } catch (Exception e) {
            log.warn("record audit operation failed, action={}", action, e);
        }
    }

    private String firstNonBlank(String first, String second) {
        return StringUtils.isNotBlank(first) ? first : second;
    }

    private Map<String, Object> buildDetail(ProceedingJoinPoint joinPoint) {
        Map<String, Object> detail = new LinkedHashMap<>();
        Object[] args = joinPoint.getArgs();
        if (args == null || args.length == 0) {
            return detail;
        }
        String[] parameterNames = null;
        if (joinPoint.getSignature() instanceof MethodSignature) {
            parameterNames = PARAMETER_NAME_DISCOVERER.getParameterNames(
                ((MethodSignature) joinPoint.getSignature()).getMethod());
        }
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (isExcluded(arg)) {
                continue;
            }
            String name = parameterNames != null && i < parameterNames.length
                && StringUtils.isNotBlank(parameterNames[i]) ? parameterNames[i] : "p" + i;
            detail.put(name, arg);
        }
        return detail;
    }

    private boolean isExcluded(Object arg) {
        return arg == null
            || arg instanceof ServletRequest
            || arg instanceof ServletResponse
            || arg instanceof BindingResult
            || arg instanceof Authentication
            || arg instanceof Principal
            || arg instanceof MultipartFile
            || arg instanceof InputStream
            || arg instanceof OutputStream;
    }

    private String resolveValue(String expressionText, ProceedingJoinPoint joinPoint) {
        if (StringUtils.isBlank(expressionText)) {
            return null;
        }
        if (!expressionText.contains("#") && !expressionText.startsWith("'")) {
            return expressionText;
        }
        try {
            EvaluationContext context = buildEvaluationContext(joinPoint);
            Expression expression = SPEL_PARSER.parseExpression(expressionText);
            Object value = expression.getValue(context);
            return value == null ? null : String.valueOf(value);
        } catch (Exception e) {
            log.debug("resolve audit expression failed, expression={}", expressionText);
            return null;
        }
    }

    private EvaluationContext buildEvaluationContext(ProceedingJoinPoint joinPoint) {
        StandardEvaluationContext context = new StandardEvaluationContext();
        Object[] args = joinPoint.getArgs();
        if (args == null) {
            return context;
        }
        for (int i = 0; i < args.length; i++) {
            context.setVariable("p" + i, args[i]);
        }
        if (joinPoint.getSignature() instanceof MethodSignature) {
            String[] parameterNames = PARAMETER_NAME_DISCOVERER.getParameterNames(
                ((MethodSignature) joinPoint.getSignature()).getMethod());
            if (parameterNames != null) {
                for (int i = 0; i < parameterNames.length && i < args.length; i++) {
                    if (StringUtils.isNotBlank(parameterNames[i])) {
                        context.setVariable(parameterNames[i], args[i]);
                    }
                }
            }
        }
        return context;
    }
}
