package com.zj.auth.permission;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * 扫描控制台控制器上的 {@link RequiresPermission}，构建请求到权限点的映射。
 *
 * <p>控制台接口权限点以代码注解为唯一真源：新增接口时在方法上声明权限点即可，
 * 无需再手工维护资源表中的接口记录。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class PermissionPointRegistry {

    /**
     * 只扫描 console 进程内的控制器，不把 master / client 纳入接口权限点体系
     */
    private static final String CONSOLE_BASE_PACKAGE = "com.zj.";

    private final ApplicationContext applicationContext;

    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    private final ReentrantLock initLock = new ReentrantLock();

    private volatile Map<String, List<PermissionRule>> rulesByMethod = Collections.emptyMap();

    private volatile List<PermissionRule> anyMethodRules = Collections.emptyList();

    private volatile boolean initialized;

    public PermissionPointRegistry(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @EventListener(ContextRefreshedEvent.class)
    public void onContextRefreshed() {
        initialize();
    }

    /**
     * 解析请求命中的权限点；未声明注解的接口返回 null，走原有 URL 资源匹配兜底。
     */
    public PermissionPoint resolve(String requestUri, String httpMethod) {
        if (StringUtils.isBlank(requestUri)) {
            return null;
        }
        ensureInitialized();
        String method = StringUtils.isBlank(httpMethod)
            ? "" : httpMethod.trim().toUpperCase(Locale.ROOT);
        PermissionPoint point = resolveByMethod(requestUri, method);
        if (Objects.isNull(point) && RequestMethod.HEAD.name().equals(method)) {
            point = resolveByMethod(requestUri, RequestMethod.GET.name());
        }
        return point;
    }

    /**
     * 返回已扫描到的全部接口规则。
     */
    public List<PermissionRule> getRules() {
        ensureInitialized();
        List<PermissionRule> allRules = new ArrayList<>(anyMethodRules);
        rulesByMethod.values().forEach(allRules::addAll);
        return Collections.unmodifiableList(allRules);
    }

    /**
     * 扫描控制器并建立请求映射，幂等且线程安全。
     */
    public void initialize() {
        if (initialized) {
            return;
        }
        initLock.lock();
        try {
            if (initialized) {
                return;
            }
            Map<String, List<PermissionRule>> methodRules = new LinkedHashMap<>();
            List<PermissionRule> anyRules = new ArrayList<>();
            List<String> unannotatedEndpoints = new ArrayList<>();
            RequestMappingHandlerMapping handlerMapping =
                applicationContext.getBean(RequestMappingHandlerMapping.class);
            Map<RequestMappingInfo, HandlerMethod> handlerMethods = handlerMapping.getHandlerMethods();
            if (Objects.nonNull(handlerMethods)) {
                for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMethods.entrySet()) {
                    collectRules(entry.getKey(), entry.getValue(), methodRules, anyRules,
                        unannotatedEndpoints);
                }
            }
            rulesByMethod = methodRules;
            anyMethodRules = anyRules;
            initialized = true;
            log.info("console permission points initialized, rules={}, unannotatedEndpoints={}",
                countRules(methodRules, anyRules), unannotatedEndpoints.size());
            if (!unannotatedEndpoints.isEmpty() && log.isDebugEnabled()) {
                log.debug("console endpoints without permission annotation: {}",
                    unannotatedEndpoints);
            }
        } finally {
            initLock.unlock();
        }
    }

    private void collectRules(RequestMappingInfo mappingInfo, HandlerMethod handlerMethod,
        Map<String, List<PermissionRule>> methodRules, List<PermissionRule> anyRules,
        List<String> unannotatedEndpoints) {
        if (Objects.isNull(handlerMethod) || Objects.isNull(mappingInfo)) {
            return;
        }
        Class<?> beanType = ClassUtils.getUserClass(handlerMethod.getBeanType());
        if (!beanType.getName().startsWith(CONSOLE_BASE_PACKAGE)) {
            return;
        }
        Set<String> patterns = Objects.isNull(mappingInfo.getPatternsCondition())
            ? Collections.emptySet() : mappingInfo.getPatternsCondition().getPatterns();
        if (patterns.isEmpty()) {
            return;
        }
        RequiresPermission annotation = resolveAnnotation(handlerMethod, beanType);
        if (Objects.isNull(annotation)) {
            unannotatedEndpoints.add(describe(mappingInfo, patterns));
            return;
        }
        Set<String> methods = resolveHttpMethods(mappingInfo);
        for (String pattern : patterns) {
            if (methods.isEmpty()) {
                anyRules.add(new PermissionRule(PermissionRule.ANY_METHOD, pattern,
                    annotation.value()));
                continue;
            }
            for (String method : methods) {
                methodRules.computeIfAbsent(method, key -> new ArrayList<>())
                    .add(new PermissionRule(method, pattern, annotation.value()));
            }
        }
    }

    private RequiresPermission resolveAnnotation(HandlerMethod handlerMethod, Class<?> beanType) {
        RequiresPermission annotation = AnnotatedElementUtils.findMergedAnnotation(
            handlerMethod.getMethod(), RequiresPermission.class);
        if (Objects.nonNull(annotation)) {
            return annotation;
        }
        return AnnotatedElementUtils.findMergedAnnotation(beanType, RequiresPermission.class);
    }

    private Set<String> resolveHttpMethods(RequestMappingInfo mappingInfo) {
        if (Objects.isNull(mappingInfo.getMethodsCondition())) {
            return Collections.emptySet();
        }
        Set<String> methods = new LinkedHashSet<>();
        mappingInfo.getMethodsCondition().getMethods()
            .forEach(requestMethod -> methods.add(requestMethod.name()));
        return methods;
    }

    private PermissionPoint resolveByMethod(String requestUri, String method) {
        List<PermissionRule> candidates = new ArrayList<>();
        List<PermissionRule> methodRules = rulesByMethod.get(method);
        if (Objects.nonNull(methodRules)) {
            candidates.addAll(methodRules);
        }
        candidates.addAll(anyMethodRules);
        PermissionRule bestRule = null;
        for (PermissionRule rule : candidates) {
            if (!pathMatcher.match(rule.getPathPattern(), requestUri)) {
                continue;
            }
            if (Objects.isNull(bestRule)
                || comparePattern(rule.getPathPattern(), bestRule.getPathPattern(), requestUri) < 0) {
                bestRule = rule;
            }
        }
        return Objects.isNull(bestRule) ? null : bestRule.getPermissionPoint();
    }

    private int comparePattern(String pattern, String otherPattern, String requestUri) {
        return pathMatcher.getPatternComparator(requestUri).compare(pattern, otherPattern);
    }

    private String describe(RequestMappingInfo mappingInfo, Set<String> patterns) {
        Set<String> methods = resolveHttpMethods(mappingInfo);
        return (methods.isEmpty() ? PermissionRule.ANY_METHOD : String.join(",", methods))
            + " " + patterns;
    }

    private int countRules(Map<String, List<PermissionRule>> methodRules,
        List<PermissionRule> anyRules) {
        int count = anyRules.size();
        for (List<PermissionRule> rules : methodRules.values()) {
            count += rules.size();
        }
        return count;
    }

    private void ensureInitialized() {
        if (!initialized) {
            initialize();
        }
    }
}
